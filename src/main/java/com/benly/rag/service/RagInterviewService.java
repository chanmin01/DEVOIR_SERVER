package com.benly.rag.service;

import com.benly.archive.entity.Company;
import com.benly.archive.repository.CompanyRepository;
import com.benly.global.exception.BusinessException;
import com.benly.pt.exception.PtErrorCode;
import com.benly.pt.repository.PtSessionRepository;
import com.benly.rag.dto.RagDocumentDtos.Source;
import com.benly.rag.dto.RagInterviewDtos.CompanyOption;
import com.benly.rag.dto.RagInterviewDtos.SourcesResponse;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagContextStatus;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.repository.RagDocumentRepository;
import com.benly.rag.repository.RagInterviewRepository;
import com.benly.rag.repository.RagInterviewRepository.Context;
import com.benly.rag.support.RagInterviewPolicy;
import com.benly.session.repository.SessionRepository;
import com.benly.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.benly.rag.exception.RagErrorCode.*;
import static com.benly.session.exception.SessionErrorCode.SESSION_FORBIDDEN;
import static com.benly.session.exception.SessionErrorCode.SESSION_NOT_FOUND;

@Slf4j
@Service
@RequiredArgsConstructor
public class RagInterviewService {

    private static final JsonMapper JSON =
            new JsonMapper();

    private final RagInterviewRepository repository;
    private final RagRetrievalService retrieval;
    private final RagDocumentRepository documents;
    private final RagAccess access;
    private final CompanyRepository companies;
    private final UserRepository users;
    private final SessionRepository sessions;
    private final PtSessionRepository ptSessions;

    public List<CompanyOption> companyOptions() {
        List<CompanyOption> resolved =
                new ArrayList<>();

        for (RagCompany code : RagCompany.values()) {
            Company company =
                    access.requireCompany(code);

            resolved.add(new CompanyOption(
                    code,
                    company.getId(),
                    company.getName(),
                    RagInterviewPolicy.companyType(code),
                    List.of(
                            RagJobRole.BACKEND,
                            RagJobRole.FRONTEND
                    ),
                    List.of()
            ));
        }

        Map<Long, Set<RagJobRole>> availability =
                repository.availableRoles(
                        resolved.stream()
                                .map(CompanyOption::companyId)
                                .toList()
                );

        return resolved.stream()
                .map(option -> new CompanyOption(
                        option.companyCode(),
                        option.companyId(),
                        option.name(),
                        option.companyType(),
                        option.supportedJobRoles(),
                        option.supportedJobRoles()
                                .stream()
                                .filter(role ->
                                        availability.getOrDefault(
                                                option.companyId(),
                                                Set.of()
                                        ).contains(role)
                                )
                                .toList()
                ))
                .toList();
    }

    @Transactional(propagation = Propagation.NEVER)
    public String prepareForQa(
            Long sessionId,
            String stage
    ) {
        Context context =
                repository.find(sessionId)
                        .orElse(null);

        if (context == null) {
            return null;
        }

        String topic = "PERSONALITY".equals(stage)
                ? "기업의 서비스, 일하는 방식, 협업과 지원 동기"
                : "기업의 서비스 특성과 신입 개발 직무의 기본 역량";

        String query =
                context.companyCode().getDisplayName()
                        + " "
                        + context.jobRole().name()
                        + " "
                        + topic;

        return prepare(sessionId, query);
    }

    @Transactional(propagation = Propagation.NEVER)
    public String enrichPt(
            Long sessionId,
            Long companyId,
            String originalContext
    ) {
        // 기존 생성 계획을 사용하는 테스트와 호출을 지원한다.
        if (sessionId == null || companyId == null) {
            return originalContext;
        }

        Context existing =
                repository.find(sessionId)
                        .orElse(null);

        if (existing == null) {
            Company entity = companies.findById(companyId)
                    .orElseThrow(() ->
                            new BusinessException(
                                    COMPANY_NOT_FOUND
                            )
                    );

            RagCompany code =
                    RagInterviewPolicy.findCompany(
                            entity.getName()
                    );

            // 기업은행 등 현재 RAG 대상이 아닌 PT는 기존대로 진행한다.
            if (code == null) {
                return originalContext;
            }

            long mappedId =
                    access.requireCompany(code).getId();

            if (mappedId != companyId) {
                throw new BusinessException(
                        COMPANY_MAPPING_INVALID
                );
            }

            JsonNode input =
                    JSON.readTree(originalContext);

            RagJobRole role =
                    RagInterviewPolicy.inferPtRole(
                            input.path("jobRole").asText()
                    );

            repository.bind(
                    sessionId,
                    companyId,
                    code,
                    role
            );
        } else if (existing.companyId() != companyId) {
            throw new BusinessException(
                    COMPANY_MAPPING_INVALID
            );
        }

        String reference = prepare(
                sessionId,
                "신입 직무 PT 발표의 문제 해결, 대안, 위험 및 "
                        + "효과 검증과 관련된 기업 서비스 정보"
        );

        if (reference == null) {
            return originalContext;
        }

        JsonNode input =
                JSON.readTree(originalContext);

        if (!input.isObject()) {
            throw new IllegalArgumentException(
                    "PT 질문 문맥은 JSON 객체여야 합니다."
            );
        }

        ObjectNode enriched = (ObjectNode) input;

        enriched.set(
                "companyContext",
                JSON.readTree(reference)
        );

        return JSON.writeValueAsString(enriched);
    }

    @Transactional(propagation = Propagation.NEVER)
    public String currentPrompt(Long sessionId) {
        if (sessionId == null || sessionId <= 0) {
            return null;
        }

        try {
            Context context =
                    repository.find(sessionId)
                            .orElse(null);

            if (context == null
                    || context.status()
                    != RagContextStatus.AVAILABLE) {
                return null;
            }

            List<Source> available =
                    availableSources(context);

            if (available.isEmpty()) {
                return null;
            }

            List<Map<String, Object>> excerpts =
                    available.stream()
                            .map(source ->
                                    Map.<String, Object>of(
                                            "chunkId",
                                            source.chunkId(),
                                            "title",
                                            RagInterviewPolicy.clip(
                                                    source.title(),
                                                    RagInterviewPolicy
                                                            .MAX_TITLE_CHARACTERS
                                            ),
                                            "content",
                                            RagInterviewPolicy.clip(
                                                    source.content(),
                                                    RagInterviewPolicy
                                                            .MAX_SOURCE_CHARACTERS
                                            )
                                    )
                            )
                            .toList();

            return JSON.writeValueAsString(
                    Map.of(
                            "companyCode",
                            context.companyCode().name(),
                            "company",
                            context.companyCode()
                                    .getDisplayName(),
                            "jobRole",
                            context.jobRole().name(),
                            "sources",
                            excerpts
                    )
            );
        } catch (RuntimeException exception) {
            log.warn(
                    "면접 근거 재사용 실패 sessionId={} exceptionType={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );

            return null;
        }
    }

    public static String attachText(
            String originalContext,
            String companyContext
    ) {
        if (companyContext == null) {
            return originalContext;
        }

        return JSON.writeValueAsString(
                Map.of(
                        "interviewContext",
                        Objects.toString(
                                originalContext,
                                ""
                        ),
                        "companyContext",
                        JSON.readTree(companyContext)
                )
        );
    }

    @Transactional(readOnly = true)
    public SourcesResponse sources(
            Long userId,
            Long sessionId
    ) {
        if (userId == null) {
            throw new BusinessException(
                    USER_UNAVAILABLE
            );
        }

        var user = users.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() ->
                        new BusinessException(
                                USER_UNAVAILABLE
                        )
                );

        var session = sessions.findById(sessionId)
                .filter(value -> !value.isDeleted())
                .orElseThrow(() ->
                        new BusinessException(
                                SESSION_NOT_FOUND
                        )
                );

        if (!session.getUser().getId().equals(userId)) {
            throw new BusinessException(
                    SESSION_FORBIDDEN
            );
        }

        var pt = ptSessions.findById(sessionId);

        if (user.isGuest() && pt.isPresent()) {
            var detail = pt.get();

            boolean expired =
                    detail.getExpiresAt() != null
                            && !detail.getExpiresAt()
                            .isAfter(Instant.now());

            if (expired
                    || detail.getRetentionClosedAt()
                    != null) {
                throw new BusinessException(
                        PtErrorCode.SESSION_EXPIRED
                );
            }
        }

        Context context =
                repository.find(sessionId)
                        .orElse(null);

        List<String> questionSources =
                repository.questionSources(sessionId);

        if (context == null) {
            return new SourcesResponse(
                    sessionId,
                    null,
                    null,
                    RagContextStatus.NOT_REQUESTED,
                    pt.isPresent()
                            ? "NOT_PREPARED"
                            : "NOT_SELECTED",
                    null,
                    questionSources,
                    List.of()
            );
        }

        List<Source> stored =
                readSources(context);

        List<Source> available =
                context.status()
                        == RagContextStatus.AVAILABLE
                        ? documents.retainAvailable(
                        context.companyId(),
                        context.jobRole(),
                        stored
                )
                        : List.of();

        RagContextStatus status =
                context.status();

        String reason =
                context.reason();

        if (status == RagContextStatus.AVAILABLE) {
            if (available.isEmpty()) {
                status =
                        RagContextStatus.WITHDRAWN;

                reason =
                        "SOURCES_UNAVAILABLE";
            } else if (available.size()
                    < stored.size()) {
                reason =
                        "PARTIAL_SOURCES_UNAVAILABLE";
            }
        }

        String preparedAt =
                context.preparedAt() == null
                        ? null
                        : context.preparedAt()
                        .toInstant(ZoneOffset.UTC)
                        .toString();

        return new SourcesResponse(
                sessionId,
                context.companyCode(),
                context.jobRole(),
                status,
                reason,
                preparedAt,
                questionSources,
                available
        );
    }

    private String prepare(
            long sessionId,
            String query
    ) {
        Context claim =
                repository.claim(sessionId);

        if (claim == null) {
            return null;
        }

        if (claim.status().finished()) {
            return currentPrompt(sessionId);
        }

        long started =
                System.nanoTime();

        RagContextStatus status;
        String reason;
        List<Source> selected;

        try {
            long mappedId =
                    access.requireCompany(
                            claim.companyCode()
                    ).getId();

            if (mappedId != claim.companyId()) {
                throw new BusinessException(
                        COMPANY_MAPPING_INVALID
                );
            }

            selected = retrieval.retrieve(
                            claim.companyCode(),
                            claim.jobRole(),
                            query
                    )
                    .items()
                    .stream()
                    .limit(
                            RagInterviewPolicy.MAX_SOURCES
                    )
                    .map(this::boundedSource)
                    .toList();

            status = selected.isEmpty()
                    ? RagContextStatus.EMPTY
                    : RagContextStatus.AVAILABLE;

            reason = selected.isEmpty()
                    ? "NO_MATCHING_SOURCE"
                    : null;
        } catch (RuntimeException exception) {
            selected = List.of();
            status = RagContextStatus.ERROR;

            reason = exception instanceof BusinessException business
                    ? ((Enum<?>) business.getErrorCode()).name()
                    : "SEARCH_FAILED";

            log.warn(
                    "면접 기업 검색 실패 sessionId={} company={} reason={}",
                    sessionId,
                    claim.companyCode(),
                    reason
            );
        }

        boolean saved = repository.complete(
                sessionId,
                claim.operationToken(),
                status,
                reason,
                JSON.writeValueAsString(selected)
        );

        if (!saved) {
            throw new BusinessException(
                    REQUEST_IN_PROGRESS
            );
        }

        log.info(
                "면접 근거 준비 완료 sessionId={} company={} "
                        + "role={} status={} sources={} elapsedMs={}",
                sessionId,
                claim.companyCode(),
                claim.jobRole(),
                status,
                selected.size(),
                (System.nanoTime() - started)
                        / 1_000_000
        );

        return currentPrompt(sessionId);
    }

    private Source boundedSource(Source source) {
        return new Source(
                source.chunkId(),
                source.documentId(),
                RagInterviewPolicy.clip(
                        source.title(),
                        RagInterviewPolicy
                                .MAX_TITLE_CHARACTERS
                ),
                source.sourceUrl(),
                source.sourceType(),
                source.jobRole(),
                source.publishedOn(),
                source.validUntil(),
                RagInterviewPolicy.clip(
                        source.content(),
                        RagInterviewPolicy
                                .MAX_SOURCE_CHARACTERS
                ),
                source.score()
        );
    }

    private List<Source> availableSources(
            Context context
    ) {
        return documents.retainAvailable(
                context.companyId(),
                context.jobRole(),
                readSources(context)
        );
    }

    private List<Source> readSources(
            Context context
    ) {
        try {
            Source[] sources = JSON.readValue(
                    context.sourcesJson(),
                    Source[].class
            );

            if (sources == null
                    || sources.length
                    > RagInterviewPolicy.MAX_SOURCES) {
                throw new IllegalStateException(
                        "저장된 근거 개수가 올바르지 않습니다."
                );
            }

            return List.copyOf(
                    Arrays.asList(sources)
            );
        } catch (RuntimeException exception) {
            throw new BusinessException(
                    INDEX_CORRUPTED
            );
        }
    }
}
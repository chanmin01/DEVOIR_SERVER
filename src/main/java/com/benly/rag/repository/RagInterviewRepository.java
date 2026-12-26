package com.benly.rag.repository;

import com.benly.global.common.KstTime;
import com.benly.global.exception.BusinessException;
import com.benly.rag.client.OpenAiEmbeddingClient;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagContextStatus;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.support.RagChunker;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.benly.rag.exception.RagErrorCode.COMPANY_MAPPING_INVALID;
import static com.benly.rag.exception.RagErrorCode.INVALID_REQUEST;
import static com.benly.rag.exception.RagErrorCode.REQUEST_IN_PROGRESS;
import static com.benly.session.exception.SessionErrorCode.SESSION_NOT_FOUND;
import static com.benly.session.exception.SessionErrorCode.SESSION_NOT_READY;

@Repository
@RequiredArgsConstructor
public class RagInterviewRepository {

    private static final int PREPARATION_LEASE_MINUTES = 2;

    private static final Set<String> OPEN_SESSION_STATUSES =
            Set.of(
                    "GENERATING",
                    "READY",
                    "IN_PROGRESS"
            );

    private final JdbcTemplate jdbc;

    public record Context(
            long sessionId,
            long companyId,
            RagCompany companyCode,
            RagJobRole jobRole,
            RagContextStatus status,
            String operationToken,
            LocalDateTime startedAt,
            LocalDateTime preparedAt,
            String reason,
            String sourcesJson
    ) {
    }

    public Optional<Context> find(long sessionId) {
        return read(sessionId, false);
    }

    @Transactional
    public void bind(
            long sessionId,
            long companyId,
            RagCompany companyCode,
            RagJobRole jobRole
    ) {
        lockOpenSession(sessionId);

        Context existing =
                read(sessionId, true).orElse(null);

        if (existing != null) {
            if (existing.companyId() != companyId
                    || existing.companyCode() != companyCode
                    || existing.jobRole() != jobRole) {
                throw new BusinessException(
                        COMPANY_MAPPING_INVALID
                );
            }

            return;
        }

        jdbc.update("""
                insert into rag_session_contexts (
                    session_id,
                    company_id,
                    company_code,
                    job_role,
                    status,
                    sources_json,
                    created_at
                )
                values (?, ?, ?, ?, 'PENDING', '[]', ?)
                """,
                sessionId,
                companyId,
                companyCode.name(),
                jobRole.name(),
                LocalDateTime.now(ZoneOffset.UTC)
        );
    }

    @Transactional
    public Context claim(long sessionId) {
        lockOpenSession(sessionId);

        Context context =
                read(sessionId, true).orElse(null);

        if (context == null) {
            return null;
        }

        if (context.status().finished()) {
            return context;
        }

        LocalDateTime now =
                LocalDateTime.now(ZoneOffset.UTC);

        if (context.status() == RagContextStatus.PREPARING
                && context.startedAt() != null
                && context.startedAt().isAfter(
                now.minusMinutes(
                        PREPARATION_LEASE_MINUTES
                )
        )) {
            throw new BusinessException(
                    REQUEST_IN_PROGRESS
            );
        }

        if (context.status() != RagContextStatus.PENDING
                && context.status()
                != RagContextStatus.PREPARING) {
            throw new BusinessException(
                    INVALID_REQUEST
            );
        }

        String token =
                UUID.randomUUID().toString();

        jdbc.update("""
                update rag_session_contexts
                set status = 'PREPARING',
                    operation_token = ?,
                    started_at = ?,
                    prepared_at = null,
                    reason = null
                where session_id = ?
                """,
                token,
                now,
                sessionId
        );

        return read(sessionId, true)
                .orElseThrow();
    }

    @Transactional
    public boolean complete(
            long sessionId,
            String operationToken,
            RagContextStatus status,
            String reason,
            String sourcesJson
    ) {
        if (!status.finished()
                || operationToken == null) {
            throw new IllegalArgumentException(
                    "검색 완료 상태와 작업 번호가 필요합니다."
            );
        }

        lockOpenSession(sessionId);

        Context current =
                read(sessionId, true).orElse(null);

        if (current == null
                || current.status()
                != RagContextStatus.PREPARING
                || !Objects.equals(
                current.operationToken(),
                operationToken
        )) {
            return false;
        }

        int updated = jdbc.update("""
                update rag_session_contexts
                set status = ?,
                    reason = ?,
                    sources_json = ?,
                    operation_token = null,
                    prepared_at = ?,
                    embedding_model = ?,
                    embedding_dimensions = ?,
                    index_version = ?
                where session_id = ?
                  and status = 'PREPARING'
                  and operation_token = ?
                """,
                status.name(),
                reason,
                sourcesJson,
                LocalDateTime.now(ZoneOffset.UTC),
                OpenAiEmbeddingClient.MODEL,
                OpenAiEmbeddingClient.DIMENSIONS,
                RagChunker.VERSION,
                sessionId,
                operationToken
        );

        return updated == 1;
    }

    public List<String> questionSources(long sessionId) {
        return jdbc.queryForList("""
                select distinct source_type
                from questions
                where session_id = ?
                order by source_type
                """,
                String.class,
                sessionId
        );
    }

    public Map<Long, Set<RagJobRole>> availableRoles(
            List<Long> companyIds
    ) {
        if (companyIds.isEmpty()) {
            return Map.of();
        }

        String placeholders = companyIds.stream()
                .map(id -> "?")
                .collect(Collectors.joining(","));

        List<Object> arguments =
                new ArrayList<>(companyIds);

        arguments.add(LocalDate.now(KstTime.KST));
        arguments.add(OpenAiEmbeddingClient.MODEL);
        arguments.add(OpenAiEmbeddingClient.DIMENSIONS);
        arguments.add(RagChunker.VERSION);

        String sql = """
                select distinct
                    d.company_id,
                    d.job_role
                from rag_documents d
                where d.company_id in (%s)
                  and d.active = true
                  and d.status = 'INDEXED'
                  and d.valid_until >= ?
                  and d.embedding_model = ?
                  and d.embedding_dimensions = ?
                  and d.index_version = ?
                  and exists (
                      select 1
                      from rag_chunks c
                      where c.document_id = d.id
                  )
                """.formatted(placeholders);

        Map<Long, Set<RagJobRole>> result =
                new HashMap<>();

        jdbc.query(
                sql,
                row -> {
                    long companyId =
                            row.getLong("company_id");

                    String role =
                            row.getString("job_role");

                    Set<RagJobRole> roles =
                            result.computeIfAbsent(
                                    companyId,
                                    ignored -> EnumSet.noneOf(
                                            RagJobRole.class
                                    )
                            );

                    if (role == null
                            || "COMMON".equals(role)) {
                        roles.add(RagJobRole.BACKEND);
                        roles.add(RagJobRole.FRONTEND);
                    } else if ("BACKEND".equals(role)) {
                        roles.add(RagJobRole.BACKEND);
                    } else if ("FRONTEND".equals(role)) {
                        roles.add(RagJobRole.FRONTEND);
                    }
                },
                arguments.toArray()
        );

        return result;
    }

    private void lockOpenSession(long sessionId) {
        List<String> statuses = jdbc.queryForList("""
                select status
                from sessions
                where id = ?
                  and deleted_at is null
                for update
                """,
                String.class,
                sessionId
        );

        if (statuses.isEmpty()) {
            throw new BusinessException(
                    SESSION_NOT_FOUND
            );
        }

        if (!OPEN_SESSION_STATUSES.contains(
                statuses.getFirst()
        )) {
            throw new BusinessException(
                    SESSION_NOT_READY
            );
        }
    }

    private Optional<Context> read(
            long sessionId,
            boolean lock
    ) {
        String sql = """
                select *
                from rag_session_contexts
                where session_id = ?
                """ + (lock ? " for update" : "");

        return jdbc.query(
                        sql,
                        (row, index) -> map(row),
                        sessionId
                )
                .stream()
                .findFirst();
    }

    private Context map(ResultSet row)
            throws SQLException {
        return new Context(
                row.getLong("session_id"),
                row.getLong("company_id"),
                RagCompany.valueOf(
                        row.getString("company_code")
                ),
                RagJobRole.valueOf(
                        row.getString("job_role")
                ),
                RagContextStatus.valueOf(
                        row.getString("status")
                ),
                row.getString("operation_token"),
                row.getObject(
                        "started_at",
                        LocalDateTime.class
                ),
                row.getObject(
                        "prepared_at",
                        LocalDateTime.class
                ),
                row.getString("reason"),
                row.getString("sources_json")
        );
    }
}
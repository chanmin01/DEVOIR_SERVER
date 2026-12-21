package com.benly.rag.service;

import com.benly.global.exception.BusinessException;
import com.benly.rag.client.OpenAiEmbeddingClient;
import com.benly.rag.config.RagProperties;
import com.benly.rag.dto.RagDocumentDtos.*;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.repository.RagDocumentRepository;
import com.benly.rag.repository.RagDocumentRepository.Candidate;
import com.benly.rag.support.RagChunker;
import com.benly.rag.support.RagVectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.benly.rag.exception.RagErrorCode.*;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NEVER)
public class RagRetrievalService {

    private final RagAccess access;
    private final RagDocumentRepository documents;
    private final OpenAiEmbeddingClient embeddings;
    private final RagProperties properties;

    private final JsonMapper mapper = new JsonMapper();

    private record Ranked(
            Candidate candidate,
            double score
    ) {
    }

    public IndexResponse index(
            Long userId,
            RagCompany company,
            long documentId
    ) {
        access.requireAdmin(userId);

        if (documentId <= 0) {
            throw new BusinessException(INVALID_REQUEST);
        }

        long companyId = access.requireCompany(company)
                .getId();

        var claim = documents.claim(
                companyId,
                documentId
        );

        if (claim.token() == null) {
            return indexed(
                    documentId,
                    claim.chunkCount()
            );
        }

        long started = System.nanoTime();

        try {
            List<String> chunks = RagChunker.split(
                    claim.document().content()
            );

            if (chunks.isEmpty()) {
                throw new BusinessException(INVALID_REQUEST);
            }

            List<double[]> vectors = new ArrayList<>();

            for (int start = 0;
                 start < chunks.size();
                 start += OpenAiEmbeddingClient.BATCH_SIZE) {

                int end = Math.min(
                        start + OpenAiEmbeddingClient.BATCH_SIZE,
                        chunks.size()
                );

                List<String> batch = chunks.subList(start, end)
                        .stream()
                        .map(chunk ->
                                claim.document().title()
                                        + "\n"
                                        + chunk
                        )
                        .toList();

                vectors.addAll(embeddings.embed(batch));
            }

            documents.complete(
                    companyId,
                    claim,
                    chunks,
                    vectors
            );

            log.info(
                    "rag_index documentId={} chunks={} elapsedMs={}",
                    documentId,
                    chunks.size(),
                    elapsedMillis(started)
            );

            return indexed(
                    documentId,
                    chunks.size()
            );

        } catch (RuntimeException exception) {
            try {
                documents.fail(
                        companyId,
                        documentId,
                        claim.token()
                );
            } catch (RuntimeException cleanupFailure) {
                log.error(
                        "rag_index cleanupFailed documentId={}",
                        documentId
                );
            }

            throw exception;
        }
    }

    public SearchResponse search(
            Long userId,
            RagCompany company,
            SearchRequest request
    ) {
        access.requireAdmin(userId);

        if (request == null) {
            throw new BusinessException(INVALID_REQUEST);
        }

        return retrieve(
                company,
                request.jobRole(),
                request.query()
        );
    }

    // PR 2에서는 면접 소유권 등을 확인한 서비스가 호출한다.
    public SearchResponse retrieve(
            RagCompany company,
            RagJobRole role,
            String query
    ) {
        if (role == null
                || query == null
                || query.isBlank()
                || query.length() > 500) {
            throw new BusinessException(INVALID_REQUEST);
        }

        long started = System.nanoTime();

        long companyId = access.requireCompany(company)
                .getId();

        int initialCount = documents.candidateCount(
                companyId,
                role
        );

        if (initialCount == 0) {
            logSearch(
                    companyId,
                    role,
                    0,
                    0,
                    started
            );

            return new SearchResponse(
                    "EMPTY",
                    List.of()
            );
        }

        double[] queryVector = embeddings.embed(List.of(
                company.getDisplayName()
                        + "\n"
                        + role.name()
                        + "\n"
                        + query.strip()
        )).getFirst();

        RagVectors.requireValid(
                queryVector,
                OpenAiEmbeddingClient.DIMENSIONS
        );

        // 외부 API 호출 중 변경된 자료 상태를 반영한다.
        List<Candidate> candidates = documents.candidates(
                companyId,
                role
        );

        List<Ranked> ranked = candidates.stream()
                .map(candidate -> new Ranked(
                        candidate,
                        RagVectors.cosine(
                                queryVector,
                                readVector(
                                        candidate.embeddingJson()
                                )
                        )
                ))
                .filter(result ->
                        result.score()
                                >= properties.getMinSimilarity()
                )
                .sorted(
                        Comparator.comparingDouble(Ranked::score)
                                .reversed()
                                .thenComparingLong(result ->
                                        result.candidate().chunkId()
                                )
                )
                .toList();

        Map<Long, Integer> perDocument = new HashMap<>();
        List<Source> selected = new ArrayList<>();

        for (Ranked result : ranked) {
            long documentId = result.candidate()
                    .documentId();

            int count = perDocument.getOrDefault(
                    documentId,
                    0
            );

            if (count >= 2) {
                continue;
            }

            selected.add(
                    result.candidate()
                            .toSource(result.score())
            );

            perDocument.put(
                    documentId,
                    count + 1
            );

            if (selected.size() == 5) {
                break;
            }
        }

        List<Source> available = documents.retainAvailable(
                companyId,
                role,
                selected
        );

        logSearch(
                companyId,
                role,
                candidates.size(),
                available.size(),
                started
        );

        return new SearchResponse(
                available.isEmpty() ? "EMPTY" : "AVAILABLE",
                List.copyOf(available)
        );
    }

    private double[] readVector(String json) {
        try {
            double[] vector = mapper.readValue(
                    json,
                    double[].class
            );

            RagVectors.requireValid(
                    vector,
                    OpenAiEmbeddingClient.DIMENSIONS
            );

            return vector;

        } catch (RuntimeException exception) {
            throw new BusinessException(INDEX_CORRUPTED);
        }
    }

    private IndexResponse indexed(
            long documentId,
            int count
    ) {
        return new IndexResponse(
                documentId,
                "INDEXED",
                count,
                OpenAiEmbeddingClient.MODEL,
                OpenAiEmbeddingClient.DIMENSIONS
        );
    }

    private void logSearch(
            long companyId,
            RagJobRole role,
            int candidates,
            int results,
            long started
    ) {
        log.info(
                "rag_search companyId={} role={} candidates={} results={} elapsedMs={}",
                companyId,
                role,
                candidates,
                results,
                elapsedMillis(started)
        );
    }

    private long elapsedMillis(long started) {
        return TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - started
        );
    }
}
package com.benly.rag.repository;

import com.benly.global.common.KstTime;
import com.benly.global.exception.BusinessException;
import com.benly.rag.client.OpenAiEmbeddingClient;
import com.benly.rag.dto.RagDocumentDtos.*;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.model.RagSourceType;
import com.benly.rag.support.RagChunker;
import com.benly.rag.support.RagVectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.benly.rag.exception.RagErrorCode.*;

@Repository
@RequiredArgsConstructor
public class RagDocumentRepository {

    private static final int MAX_CANDIDATES = 1000;

    private static final String ELIGIBLE = """
            from rag_chunks c
            join rag_documents d on d.id = c.document_id
            where d.company_id = ?
              and d.active = true
              and d.status = 'INDEXED'
              and d.valid_until >= ?
              and (
                  d.job_role is null
                  or d.job_role = 'COMMON'
                  or d.job_role = ?
              )
              and d.embedding_model = ?
              and d.embedding_dimensions = ?
              and d.index_version = ?
            """;

    private final JdbcTemplate jdbc;

    private final JsonMapper mapper = new JsonMapper();

    public record IndexClaim(
            Document document,
            String token,
            int chunkCount
    ) {
    }

    public record Candidate(
            long chunkId,
            long documentId,
            String title,
            String sourceUrl,
            RagSourceType sourceType,
            String jobRole,
            String publishedOn,
            String validUntil,
            String content,
            String embeddingJson
    ) {
        public Source toSource(double score) {
            return new Source(
                    chunkId,
                    documentId,
                    title,
                    sourceUrl,
                    sourceType,
                    jobRole,
                    publishedOn,
                    validUntil,
                    content,
                    score
            );
        }
    }

    private record IndexState(
            Document document,
            String urlHash,
            String token,
            LocalDateTime startedAt,
            String model,
            int dimensions,
            String version,
            int chunkCount
    ) {
    }

    private static String dateString(
            ResultSet row,
            String column
    ) throws SQLException {
        var value = row.getDate(column);

        return value == null
                ? null
                : value.toLocalDate().toString();
    }

    private static Document mapDocument(
            ResultSet row,
            int index
    ) throws SQLException {
        return new Document(
                row.getLong("id"),
                row.getLong("company_id"),
                row.getString("title"),
                row.getString("source_url"),
                RagSourceType.valueOf(
                        row.getString("source_type")
                ),
                row.getString("job_role"),
                row.getString("content_text"),
                dateString(row, "published_on"),
                dateString(row, "valid_until"),
                row.getString("status"),
                row.getBoolean("active"),
                KstTime.format(
                        row.getObject(
                                "created_at",
                                LocalDateTime.class
                        )
                )
        );
    }

    @Transactional
    public Document register(
            long companyId,
            RegisterRequest request,
            String urlHash,
            String revisionHash
    ) {
        lockCompany(companyId);

        var existing = jdbc.query("""
                select *
                from rag_documents
                where company_id = ?
                  and source_url_hash = ?
                  and content_hash = ?
                """,
                RagDocumentRepository::mapDocument,
                companyId,
                urlHash,
                revisionHash
        );

        if (!existing.isEmpty()) {
            Document document = existing.getFirst();

            if (!document.active()) {
                throw new BusinessException(DOCUMENT_NOT_ACTIVE);
            }

            return document;
        }

        // 이전 버전은 신규 버전의 색인이 끝날 때까지 유지한다.
        jdbc.update("""
                insert into rag_documents (
                    company_id,
                    title,
                    source_url,
                    source_url_hash,
                    content_hash,
                    source_type,
                    job_role,
                    content_text,
                    published_on,
                    valid_until,
                    status,
                    active,
                    created_at
                )
                values (
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    'REGISTERED', true, ?
                )
                """,
                companyId,
                request.title(),
                request.sourceUrl(),
                urlHash,
                revisionHash,
                request.sourceType().name(),
                request.jobRole(),
                request.content(),
                request.publishedOn(),
                request.validUntil(),
                LocalDateTime.now()
        );

        return jdbc.query("""
                select *
                from rag_documents
                where company_id = ?
                  and source_url_hash = ?
                  and content_hash = ?
                """,
                RagDocumentRepository::mapDocument,
                companyId,
                urlHash,
                revisionHash
        ).getFirst();
    }

    public Document get(
            long companyId,
            long documentId
    ) {
        return jdbc.query("""
                select *
                from rag_documents
                where company_id = ?
                  and id = ?
                """,
                        RagDocumentRepository::mapDocument,
                        companyId,
                        documentId
                ).stream()
                .findFirst()
                .orElseThrow(() ->
                        new BusinessException(DOCUMENT_NOT_FOUND)
                );
    }

    public DocumentPage list(
            long companyId,
            int page
    ) {
        var rows = jdbc.query("""
                select *
                from rag_documents
                where company_id = ?
                order by id desc
                limit 21 offset ?
                """,
                (row, index) -> new Summary(
                        row.getLong("id"),
                        row.getString("title"),
                        RagSourceType.valueOf(
                                row.getString("source_type")
                        ),
                        row.getString("job_role"),
                        dateString(row, "published_on"),
                        dateString(row, "valid_until"),
                        row.getString("status"),
                        row.getBoolean("active")
                ),
                companyId,
                page * 20
        );

        return new DocumentPage(
                rows.stream().limit(20).toList(),
                page,
                rows.size() > 20
        );
    }

    @Transactional
    public void archive(
            long companyId,
            long documentId
    ) {
        lockCompany(companyId);
        locked(companyId, documentId);

        jdbc.update("""
                update rag_documents
                set active = false,
                    status = 'ARCHIVED',
                    index_token = null,
                    index_started_at = null
                where company_id = ?
                  and id = ?
                """,
                companyId,
                documentId
        );
    }

    @Transactional
    public IndexClaim claim(
            long companyId,
            long documentId
    ) {
        lockCompany(companyId);

        IndexState state = locked(companyId, documentId);
        requireUsable(state.document());

        if ("INDEXED".equals(state.document().status())) {
            if (!OpenAiEmbeddingClient.MODEL.equals(state.model())
                    || state.dimensions()
                    != OpenAiEmbeddingClient.DIMENSIONS
                    || !RagChunker.VERSION.equals(state.version())) {
                throw new BusinessException(INDEX_VERSION_MISMATCH);
            }

            return new IndexClaim(
                    state.document(),
                    null,
                    state.chunkCount()
            );
        }

        requireLatest(
                companyId,
                documentId,
                state.urlHash()
        );

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        if ("INDEXING".equals(state.document().status())
                && state.startedAt() != null
                && state.startedAt().isAfter(now.minusMinutes(10))) {
            throw new BusinessException(REQUEST_IN_PROGRESS);
        }

        String token = UUID.randomUUID().toString();

        jdbc.update("""
                update rag_documents
                set status = 'INDEXING',
                    index_token = ?,
                    index_started_at = ?
                where company_id = ?
                  and id = ?
                """,
                token,
                now,
                companyId,
                documentId
        );

        return new IndexClaim(
                state.document(),
                token,
                0
        );
    }

    @Transactional
    public void complete(
            long companyId,
            IndexClaim claim,
            List<String> chunks,
            List<double[]> vectors
    ) {
        lockCompany(companyId);

        long documentId = claim.document().id();
        IndexState state = locked(companyId, documentId);

        requireUsable(state.document());

        if (!"INDEXING".equals(state.document().status())
                || claim.token() == null
                || !claim.token().equals(state.token())) {
            throw new BusinessException(REQUEST_IN_PROGRESS);
        }

        requireLatest(
                companyId,
                documentId,
                state.urlHash()
        );

        if (chunks == null
                || vectors == null
                || chunks.isEmpty()
                || chunks.size() != vectors.size()
                || chunks.size() > 100) {
            throw new BusinessException(INVALID_REQUEST);
        }

        for (int index = 0; index < chunks.size(); index++) {
            String chunk = chunks.get(index);

            if (chunk == null || chunk.isBlank()) {
                throw new BusinessException(INVALID_REQUEST);
            }

            RagVectors.requireValid(
                    vectors.get(index),
                    OpenAiEmbeddingClient.DIMENSIONS
            );

            jdbc.update("""
                    insert into rag_chunks (
                        document_id,
                        chunk_number,
                        content_text,
                        embedding_json
                    )
                    values (?, ?, ?, ?)
                    """,
                    documentId,
                    index,
                    chunk,
                    mapper.writeValueAsString(vectors.get(index))
            );
        }

        jdbc.update("""
                update rag_documents
                set status = 'INDEXED',
                    index_token = null,
                    index_started_at = null,
                    embedding_model = ?,
                    embedding_dimensions = ?,
                    index_version = ?,
                    chunk_count = ?,
                    indexed_at = ?
                where company_id = ?
                  and id = ?
                """,
                OpenAiEmbeddingClient.MODEL,
                OpenAiEmbeddingClient.DIMENSIONS,
                RagChunker.VERSION,
                chunks.size(),
                LocalDateTime.now(ZoneOffset.UTC),
                companyId,
                documentId
        );

        // 새 색인 게시와 구 버전 제외를 한 트랜잭션에서 처리한다.
        jdbc.update("""
                update rag_documents
                set active = false,
                    status = 'ARCHIVED',
                    index_token = null,
                    index_started_at = null
                where company_id = ?
                  and source_url_hash = ?
                  and id < ?
                  and active = true
                """,
                companyId,
                state.urlHash(),
                documentId
        );
    }

    @Transactional
    public void fail(
            long companyId,
            long documentId,
            String token
    ) {
        jdbc.update("""
                update rag_documents
                set status = 'FAILED',
                    index_token = null,
                    index_started_at = null
                where company_id = ?
                  and id = ?
                  and active = true
                  and status = 'INDEXING'
                  and index_token = ?
                """,
                companyId,
                documentId,
                token
        );
    }

    public int candidateCount(
            long companyId,
            RagJobRole role
    ) {
        List<Long> ids = jdbc.queryForList(
                "select c.id " + ELIGIBLE + " limit 1001",
                Long.class,
                parameters(companyId, role)
        );

        requireWithinLimit(ids.size());
        return ids.size();
    }

    public List<Candidate> candidates(
            long companyId,
            RagJobRole role
    ) {
        String sql = """
                select
                    c.id as chunk_id,
                    d.id as document_id,
                    d.title,
                    d.source_url,
                    d.source_type,
                    d.job_role,
                    d.published_on,
                    d.valid_until,
                    c.content_text,
                    c.embedding_json
                """ + ELIGIBLE + """
                order by c.id
                limit 1001
                """;

        var rows = jdbc.query(
                sql,
                (row, index) -> new Candidate(
                        row.getLong("chunk_id"),
                        row.getLong("document_id"),
                        row.getString("title"),
                        row.getString("source_url"),
                        RagSourceType.valueOf(
                                row.getString("source_type")
                        ),
                        row.getString("job_role"),
                        dateString(row, "published_on"),
                        dateString(row, "valid_until"),
                        row.getString("content_text"),
                        row.getString("embedding_json")
                ),
                parameters(companyId, role)
        );

        requireWithinLimit(rows.size());
        return rows;
    }

    public List<Source> retainAvailable(
            long companyId,
            RagJobRole role,
            List<Source> selected
    ) {
        if (selected.isEmpty()) {
            return List.of();
        }

        String placeholders = selected.stream()
                .map(source -> "?")
                .collect(Collectors.joining(","));

        List<Object> arguments = new ArrayList<>(
                Arrays.asList(parameters(companyId, role))
        );

        selected.forEach(source ->
                arguments.add(source.chunkId())
        );

        Set<Long> available = Set.copyOf(
                jdbc.queryForList(
                        "select c.id " + ELIGIBLE
                                + " and c.id in ("
                                + placeholders
                                + ")",
                        Long.class,
                        arguments.toArray()
                )
        );

        return selected.stream()
                .filter(source ->
                        available.contains(source.chunkId())
                )
                .toList();
    }

    private Object[] parameters(
            long companyId,
            RagJobRole role
    ) {
        return new Object[]{
                companyId,
                LocalDate.now(KstTime.KST),
                role.name(),
                OpenAiEmbeddingClient.MODEL,
                OpenAiEmbeddingClient.DIMENSIONS,
                RagChunker.VERSION
        };
    }

    private void requireWithinLimit(int size) {
        if (size > MAX_CANDIDATES) {
            throw new BusinessException(SEARCH_LIMIT_EXCEEDED);
        }
    }

    private void lockCompany(long companyId) {
        var ids = jdbc.queryForList(
                "select id from companies where id = ? for update",
                Long.class,
                companyId
        );

        if (ids.isEmpty()) {
            throw new BusinessException(COMPANY_NOT_FOUND);
        }
    }

    private IndexState locked(
            long companyId,
            long documentId
    ) {
        return jdbc.query("""
                select *
                from rag_documents
                where company_id = ?
                  and id = ?
                for update
                """,
                        (row, index) -> new IndexState(
                                mapDocument(row, index),
                                row.getString("source_url_hash"),
                                row.getString("index_token"),
                                row.getObject(
                                        "index_started_at",
                                        LocalDateTime.class
                                ),
                                row.getString("embedding_model"),
                                row.getInt("embedding_dimensions"),
                                row.getString("index_version"),
                                row.getInt("chunk_count")
                        ),
                        companyId,
                        documentId
                ).stream()
                .findFirst()
                .orElseThrow(() ->
                        new BusinessException(DOCUMENT_NOT_FOUND)
                );
    }

    private void requireLatest(
            long companyId,
            long documentId,
            String urlHash
    ) {
        var newer = jdbc.queryForList("""
                select id
                from rag_documents
                where company_id = ?
                  and source_url_hash = ?
                  and id > ?
                  and active = true
                limit 1
                """,
                Long.class,
                companyId,
                urlHash,
                documentId
        );

        if (!newer.isEmpty()) {
            throw new BusinessException(DOCUMENT_SUPERSEDED);
        }
    }

    private void requireUsable(Document document) {
        if (!document.active()) {
            throw new BusinessException(DOCUMENT_NOT_ACTIVE);
        }

        if (LocalDate.parse(document.validUntil())
                .isBefore(LocalDate.now(KstTime.KST))) {
            throw new BusinessException(DOCUMENT_EXPIRED);
        }
    }
}
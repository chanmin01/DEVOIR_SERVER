package com.benly.rag;

import com.benly.archive.entity.Company;
import com.benly.global.exception.BusinessException;
import com.benly.rag.client.OpenAiEmbeddingClient;
import com.benly.rag.config.RagProperties;
import com.benly.rag.dto.RagDocumentDtos.Source;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.model.RagSourceType;
import com.benly.rag.repository.RagDocumentRepository;
import com.benly.rag.repository.RagDocumentRepository.Candidate;
import com.benly.rag.service.RagAccess;
import com.benly.rag.service.RagRetrievalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static com.benly.rag.exception.RagErrorCode.FORBIDDEN;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RagRetrievalServiceTest {

    private RagAccess access;
    private RagDocumentRepository documents;
    private OpenAiEmbeddingClient embeddings;
    private RagRetrievalService service;

    @BeforeEach
    void setup() {
        access = mock(RagAccess.class);
        documents = mock(RagDocumentRepository.class);
        embeddings = mock(OpenAiEmbeddingClient.class);

        var company = mock(Company.class);

        when(company.getId()).thenReturn(1L);

        when(access.requireCompany(RagCompany.NAVER))
                .thenReturn(company);

        service = new RagRetrievalService(
                access,
                documents,
                embeddings,
                new RagProperties()
        );

        when(documents.retainAvailable(
                eq(1L),
                eq(RagJobRole.BACKEND),
                anyList()
        )).thenAnswer(invocation ->
                invocation.getArgument(2)
        );
    }

    private double[] vector() {
        double[] vector =
                new double[OpenAiEmbeddingClient.DIMENSIONS];

        vector[0] = 1;
        return vector;
    }

    private Candidate candidate(
            long chunkId,
            long documentId
    ) {
        return new Candidate(
                chunkId,
                documentId,
                "공식 자료",
                "https://www.navercorp.com/test",
                RagSourceType.SERVICE,
                null,
                null,
                "2027-12-31",
                "검색된 문단",
                new JsonMapper().writeValueAsString(
                        vector()
                )
        );
    }

    @Test
    void emptyCandidatesDoNotCallEmbedding() {
        when(documents.candidateCount(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(0);

        var response = service.retrieve(
                RagCompany.NAVER,
                RagJobRole.BACKEND,
                "서비스 안정성"
        );

        assertEquals("EMPTY", response.status());
        assertTrue(response.items().isEmpty());

        verifyNoInteractions(embeddings);
    }

    @Test
    void limitsTotalAndPerDocumentResults() {
        when(documents.candidateCount(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(7);

        when(documents.candidates(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(List.of(
                candidate(1, 10),
                candidate(2, 10),
                candidate(3, 10),
                candidate(4, 20),
                candidate(5, 20),
                candidate(6, 30),
                candidate(7, 40)
        ));

        when(embeddings.embed(anyList()))
                .thenReturn(List.of(vector()));

        var response = service.retrieve(
                RagCompany.NAVER,
                RagJobRole.BACKEND,
                "서비스 안정성"
        );

        assertEquals(
                "AVAILABLE",
                response.status()
        );

        assertEquals(
                5,
                response.items().size()
        );

        assertEquals(
                2L,
                response.items().stream()
                        .filter(source ->
                                source.documentId() == 10
                        )
                        .count()
        );

        var order = inOrder(
                documents,
                embeddings
        );

        order.verify(documents).candidateCount(
                1L,
                RagJobRole.BACKEND
        );

        order.verify(embeddings).embed(anyList());

        order.verify(documents).candidates(
                1L,
                RagJobRole.BACKEND
        );

        order.verify(documents).retainAvailable(
                eq(1L),
                eq(RagJobRole.BACKEND),
                anyList()
        );
    }

    @Test
    void refreshesCandidatesAfterEmbedding() {
        when(documents.candidateCount(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(1);

        when(embeddings.embed(anyList()))
                .thenReturn(List.of(vector()));

        // 임베딩 호출 중 자료가 제외된 상황.
        when(documents.candidates(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(List.of());

        var response = service.retrieve(
                RagCompany.NAVER,
                RagJobRole.BACKEND,
                "서비스 안정성"
        );

        assertEquals("EMPTY", response.status());
        assertTrue(response.items().isEmpty());
    }

    @Test
    void finalCheckCanRemoveSelectedSource() {
        when(documents.candidateCount(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(1);

        when(documents.candidates(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(List.of(
                candidate(1, 10)
        ));

        when(embeddings.embed(anyList()))
                .thenReturn(List.of(vector()));

        when(documents.retainAvailable(
                eq(1L),
                eq(RagJobRole.BACKEND),
                anyList()
        )).thenReturn(List.<Source>of());

        var response = service.retrieve(
                RagCompany.NAVER,
                RagJobRole.BACKEND,
                "서비스 안정성"
        );

        assertEquals("EMPTY", response.status());
        assertTrue(response.items().isEmpty());
    }

    @Test
    void adminCheckRunsBeforeIndexing() {
        doThrow(new BusinessException(FORBIDDEN))
                .when(access)
                .requireAdmin(5L);

        assertThrows(
                BusinessException.class,
                () -> service.index(
                        5L,
                        RagCompany.NAVER,
                        1L
                )
        );

        verifyNoInteractions(
                documents,
                embeddings
        );
    }
}
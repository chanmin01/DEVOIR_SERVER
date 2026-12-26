package com.benly.rag;

import com.benly.archive.entity.Company;
import com.benly.archive.repository.CompanyRepository;
import com.benly.global.exception.BusinessException;
import com.benly.pt.entity.PtSession;
import com.benly.pt.exception.PtErrorCode;
import com.benly.pt.repository.PtSessionRepository;
import com.benly.rag.dto.RagDocumentDtos.SearchResponse;
import com.benly.rag.dto.RagDocumentDtos.Source;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagContextStatus;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.model.RagSourceType;
import com.benly.rag.repository.RagDocumentRepository;
import com.benly.rag.repository.RagInterviewRepository;
import com.benly.rag.repository.RagInterviewRepository.Context;
import com.benly.rag.service.RagAccess;
import com.benly.rag.service.RagInterviewService;
import com.benly.rag.service.RagRetrievalService;
import com.benly.session.entity.Session;
import com.benly.session.repository.SessionRepository;
import com.benly.user.entity.User;
import com.benly.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static com.benly.rag.exception.RagErrorCode.EMBEDDING_FAILED;
import static com.benly.session.exception.SessionErrorCode.SESSION_FORBIDDEN;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RagInterviewServiceTest {

    @Mock
    RagInterviewRepository repository;

    @Mock
    RagRetrievalService retrieval;

    @Mock
    RagDocumentRepository documents;

    @Mock
    RagAccess access;

    @Mock
    CompanyRepository companies;

    @Mock
    UserRepository users;

    @Mock
    SessionRepository sessions;

    @Mock
    PtSessionRepository ptSessions;

    @InjectMocks
    RagInterviewService service;

    private final JsonMapper mapper =
            new JsonMapper();

    private Source source() {
        return new Source(
                31L,
                7L,
                "공식 서비스 자료",
                "https://www.navercorp.com/test",
                RagSourceType.SERVICE,
                "BACKEND",
                null,
                "2099-12-31",
                "기업의 공식 서비스 설명입니다.",
                0.8
        );
    }

    private Context context(
            RagContextStatus status,
            String token,
            String reason,
            List<Source> sources
    ) {
        LocalDateTime now =
                LocalDateTime.now(ZoneOffset.UTC);

        return new Context(
                10L,
                1L,
                RagCompany.NAVER,
                RagJobRole.BACKEND,
                status,
                token,
                now,
                status.finished() ? now : null,
                reason,
                mapper.writeValueAsString(sources)
        );
    }

    private void mappedCompany() {
        Company company =
                mock(Company.class);

        when(company.getId())
                .thenReturn(1L);

        when(access.requireCompany(
                RagCompany.NAVER
        )).thenReturn(company);
    }

    @Test
    void legacySessionDoesNotSearch() {
        when(repository.find(10L))
                .thenReturn(Optional.empty());

        assertNull(
                service.prepareForQa(
                        10L,
                        "TECHNICAL"
                )
        );

        verifyNoInteractions(retrieval);
    }

    @Test
    void preparesOnceAndReusesSources() {
        mappedCompany();

        var pending = context(
                RagContextStatus.PENDING,
                null,
                null,
                List.of()
        );

        var claim = context(
                RagContextStatus.PREPARING,
                "token",
                null,
                List.of()
        );

        var available = context(
                RagContextStatus.AVAILABLE,
                null,
                null,
                List.of(source())
        );

        when(repository.find(10L))
                .thenReturn(
                        Optional.of(pending),
                        Optional.of(available)
                );

        when(repository.claim(10L))
                .thenReturn(
                        claim,
                        available
                );

        when(retrieval.retrieve(
                eq(RagCompany.NAVER),
                eq(RagJobRole.BACKEND),
                anyString()
        )).thenReturn(
                new SearchResponse(
                        "AVAILABLE",
                        List.of(source())
                )
        );

        when(repository.complete(
                eq(10L),
                eq("token"),
                eq(RagContextStatus.AVAILABLE),
                isNull(),
                anyString()
        )).thenReturn(true);

        when(documents.retainAvailable(
                eq(1L),
                eq(RagJobRole.BACKEND),
                anyList()
        )).thenAnswer(invocation ->
                invocation.getArgument(2)
        );

        String first = service.prepareForQa(
                10L,
                "TECHNICAL"
        );

        String second = service.prepareForQa(
                10L,
                "TECHNICAL"
        );

        assertNotNull(first);
        assertEquals(first, second);

        verify(retrieval, times(1)).retrieve(
                eq(RagCompany.NAVER),
                eq(RagJobRole.BACKEND),
                anyString()
        );
    }

    @Test
    void searchFailureIsSavedAndReturnsNoReference() {
        mappedCompany();

        var pending = context(
                RagContextStatus.PENDING,
                null,
                null,
                List.of()
        );

        var claim = context(
                RagContextStatus.PREPARING,
                "token",
                null,
                List.of()
        );

        var failed = context(
                RagContextStatus.ERROR,
                null,
                "EMBEDDING_FAILED",
                List.of()
        );

        when(repository.find(10L))
                .thenReturn(
                        Optional.of(pending),
                        Optional.of(failed)
                );

        when(repository.claim(10L))
                .thenReturn(claim);

        when(retrieval.retrieve(
                eq(RagCompany.NAVER),
                eq(RagJobRole.BACKEND),
                anyString()
        )).thenThrow(
                new BusinessException(
                        EMBEDDING_FAILED
                )
        );

        when(repository.complete(
                10L,
                "token",
                RagContextStatus.ERROR,
                "EMBEDDING_FAILED",
                "[]"
        )).thenReturn(true);

        assertNull(
                service.prepareForQa(
                        10L,
                        "TECHNICAL"
                )
        );

        verify(repository).complete(
                10L,
                "token",
                RagContextStatus.ERROR,
                "EMBEDDING_FAILED",
                "[]"
        );
    }

    @Test
    void withdrawnSourcesAreNotSentAgain() {
        var available = context(
                RagContextStatus.AVAILABLE,
                null,
                null,
                List.of(source())
        );

        when(repository.find(10L))
                .thenReturn(Optional.of(available));

        when(documents.retainAvailable(
                eq(1L),
                eq(RagJobRole.BACKEND),
                anyList()
        )).thenReturn(List.of());

        assertNull(
                service.currentPrompt(10L)
        );

        verifyNoInteractions(retrieval);
    }

    @Test
    void unsupportedPtCompanyKeepsOriginalContext() {
        when(repository.find(10L))
                .thenReturn(Optional.empty());

        Company company =
                mock(Company.class);

        when(company.getName())
                .thenReturn("기업은행");

        when(companies.findById(99L))
                .thenReturn(Optional.of(company));

        String original =
                "{\"jobRole\":\"백엔드\"}";

        assertEquals(
                original,
                service.enrichPt(
                        10L,
                        99L,
                        original
                )
        );

        verifyNoInteractions(
                retrieval,
                access
        );
    }

    @Test
    void anotherUserCannotReadSources() {
        User requester =
                mock(User.class);

        User owner =
                mock(User.class);

        Session session =
                mock(Session.class);

        when(users.findByIdAndDeletedAtIsNull(2L))
                .thenReturn(Optional.of(requester));

        when(sessions.findById(10L))
                .thenReturn(Optional.of(session));

        when(session.getUser())
                .thenReturn(owner);

        when(owner.getId())
                .thenReturn(3L);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.sources(2L, 10L)
        );

        assertSame(
                SESSION_FORBIDDEN,
                exception.getErrorCode()
        );

        verifyNoInteractions(repository);
    }

    @Test
    void expiredGuestPtCannotReadSources() {
        User guest =
                mock(User.class);

        Session session =
                mock(Session.class);

        PtSession detail =
                mock(PtSession.class);

        when(users.findByIdAndDeletedAtIsNull(2L))
                .thenReturn(Optional.of(guest));

        when(guest.isGuest())
                .thenReturn(true);

        when(guest.getId())
                .thenReturn(2L);

        when(sessions.findById(10L))
                .thenReturn(Optional.of(session));

        when(session.getUser())
                .thenReturn(guest);

        when(ptSessions.findById(10L))
                .thenReturn(Optional.of(detail));

        when(detail.getExpiresAt())
                .thenReturn(
                        Instant.now().minusSeconds(60)
                );

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.sources(2L, 10L)
        );

        assertSame(
                PtErrorCode.SESSION_EXPIRED,
                exception.getErrorCode()
        );

        verifyNoInteractions(repository);
    }
}
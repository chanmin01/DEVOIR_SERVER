package com.benly.rag.service;

import com.benly.global.exception.BusinessException;
import com.benly.rag.repository.RagInterviewRepository;
import com.benly.rag.support.RagInterviewPolicy;
import com.benly.session.dto.SessionCreateRequest;
import com.benly.session.dto.SessionCreateResponse;
import com.benly.session.service.SessionService;
import com.benly.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.benly.rag.exception.RagErrorCode.INVALID_REQUEST;
import static com.benly.rag.exception.RagErrorCode.USER_UNAVAILABLE;

@Service
@RequiredArgsConstructor
public class RagSessionCreationService {

    private final SessionService sessionService;
    private final UserRepository users;
    private final RagAccess access;
    private final RagInterviewRepository repository;

    @Transactional
    public SessionCreateResponse create(
            Long userId,
            SessionCreateRequest request
    ) {
        if (userId == null) {
            throw new BusinessException(
                    USER_UNAVAILABLE
            );
        }

        var user = users.findByIdForUpdate(userId)
                .filter(value -> !value.isDeleted())
                .orElseThrow(() ->
                        new BusinessException(
                                USER_UNAVAILABLE
                        )
                );

        if (request.companyCode() == null) {
            return sessionService.createSession(
                    user.getId(),
                    request
            );
        }

        if (!"TECHNICAL".equals(
                request.interviewStage()
        ) && !"PERSONALITY".equals(
                request.interviewStage()
        )) {
            throw new BusinessException(
                    INVALID_REQUEST
            );
        }

        var role = RagInterviewPolicy.requireQaRole(
                request.jobRole()
        );

        String companyType =
                RagInterviewPolicy.companyType(
                        request.companyCode()
                );

        if (!companyType.equals(
                request.companyType()
        )) {
            throw new BusinessException(
                    INVALID_REQUEST
            );
        }

        var company = access.requireCompany(
                request.companyCode()
        );

        var normalized = new SessionCreateRequest(
                companyType,
                request.interviewStage(),
                company.getName(),
                role.name(),
                request.jobDescription(),
                request.docId(),
                request.companyCode()
        );

        SessionCreateResponse response =
                sessionService.createSession(
                        userId,
                        normalized
                );

        repository.bind(
                response.sessionId(),
                company.getId(),
                request.companyCode(),
                role
        );

        return response;
    }
}
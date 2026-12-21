package com.benly.rag.service;

import com.benly.global.common.KstTime;
import com.benly.global.exception.BusinessException;
import com.benly.rag.dto.RagDocumentDtos.*;
import com.benly.rag.model.RagCompany;
import com.benly.rag.repository.RagDocumentRepository;
import com.benly.rag.support.RagDocumentPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static com.benly.rag.exception.RagErrorCode.INVALID_REQUEST;

@Service
@RequiredArgsConstructor
public class RagDocumentService {

    private final RagAccess access;
    private final RagDocumentRepository documents;

    public List<CompanyOption> companies(Long userId) {
        access.requireAdmin(userId);

        return Arrays.stream(RagCompany.values())
                .map(company -> {
                    var entity = access.requireCompany(company);

                    return new CompanyOption(
                            company.name(),
                            entity.getId(),
                            entity.getName()
                    );
                })
                .toList();
    }

    public Document register(
            Long userId,
            RagCompany company,
            RegisterRequest request
    ) {
        access.requireAdmin(userId);

        var entity = access.requireCompany(company);

        RegisterRequest normalized = RagDocumentPolicy.normalize(
                company,
                request,
                LocalDate.now(KstTime.KST)
        );

        return documents.register(
                entity.getId(),
                normalized,
                RagDocumentPolicy.urlHash(
                        normalized.sourceUrl()
                ),
                RagDocumentPolicy.revisionHash(normalized)
        );
    }

    public DocumentPage list(
            Long userId,
            RagCompany company,
            int page
    ) {
        access.requireAdmin(userId);

        if (page < 0 || page > 10000) {
            throw new BusinessException(INVALID_REQUEST);
        }

        return documents.list(
                access.requireCompany(company).getId(),
                page
        );
    }

    public Document get(
            Long userId,
            RagCompany company,
            long documentId
    ) {
        access.requireAdmin(userId);
        requirePositiveId(documentId);

        return documents.get(
                access.requireCompany(company).getId(),
                documentId
        );
    }

    public void archive(
            Long userId,
            RagCompany company,
            long documentId
    ) {
        access.requireAdmin(userId);
        requirePositiveId(documentId);

        documents.archive(
                access.requireCompany(company).getId(),
                documentId
        );
    }

    private void requirePositiveId(long id) {
        if (id <= 0) {
            throw new BusinessException(INVALID_REQUEST);
        }
    }
}
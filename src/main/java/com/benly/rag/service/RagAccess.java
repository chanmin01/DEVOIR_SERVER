package com.benly.rag.service;

import com.benly.archive.entity.Company;
import com.benly.archive.repository.CompanyRepository;
import com.benly.archive.support.CompanyNameNormalizer;
import com.benly.global.exception.BusinessException;
import com.benly.rag.config.RagProperties;
import com.benly.rag.model.RagCompany;
import com.benly.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import static com.benly.rag.exception.RagErrorCode.*;

@Component
@RequiredArgsConstructor
public class RagAccess {

    private final RagProperties properties;
    private final UserRepository users;
    private final CompanyRepository companies;

    public void requireAdmin(Long userId) {
        if (userId == null) {
            throw new BusinessException(USER_UNAVAILABLE);
        }

        var user = users.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(USER_UNAVAILABLE));

        if (user.isGuest()
                || !properties.getAdminUserIds().contains(userId)) {
            throw new BusinessException(FORBIDDEN);
        }
    }

    public Company requireCompany(RagCompany company) {
        Long configuredId = properties.getCompanyIds()
                .get(company.getConfigKey());

        Company entity;

        if (configuredId != null) {
            if (configuredId <= 0) {
                throw new BusinessException(COMPANY_MAPPING_INVALID);
            }

            entity = companies.findById(configuredId)
                    .orElseThrow(() ->
                            new BusinessException(COMPANY_NOT_FOUND)
                    );
        } else {
            String normalized = CompanyNameNormalizer.normalize(
                    company.getDisplayName()
            );

            entity = companies.findByNormalizedName(normalized)
                    .orElseThrow(() ->
                            new BusinessException(COMPANY_NOT_FOUND)
                    );
        }

        String normalizedName = CompanyNameNormalizer.normalize(
                entity.getName()
        );

        if (!company.getNormalizedNames().contains(normalizedName)) {
            throw new BusinessException(COMPANY_MAPPING_INVALID);
        }

        return entity;
    }
}
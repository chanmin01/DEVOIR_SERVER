package com.benly.rag.dto;

import com.benly.rag.dto.RagDocumentDtos.Source;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagContextStatus;
import com.benly.rag.model.RagJobRole;

import java.util.List;

public final class RagInterviewDtos {

    private RagInterviewDtos() {
    }

    public record CompanyOption(
            RagCompany companyCode,
            long companyId,
            String name,
            String companyType,
            List<RagJobRole> supportedJobRoles,
            List<RagJobRole> ragAvailableJobRoles
    ) {
    }

    public record SourcesResponse(
            long sessionId,
            RagCompany companyCode,
            RagJobRole jobRole,
            RagContextStatus retrievalStatus,
            String reason,
            String preparedAt,
            List<String> questionSourceTypes,
            List<Source> sources
    ) {
    }
}
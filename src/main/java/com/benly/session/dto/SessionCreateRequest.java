package com.benly.session.dto;

import com.benly.rag.model.RagCompany;
import jakarta.validation.constraints.NotBlank;

public record SessionCreateRequest(
        @NotBlank(message = "기업 유형은 필수입니다.")
        String companyType,

        @NotBlank(message = "면접 단계는 필수입니다.")
        String interviewStage,

        String companyName,
        String jobRole,
        String jobDescription,
        Long docId,

        RagCompany companyCode
) {

    public SessionCreateRequest(
            String companyType,
            String interviewStage,
            String companyName,
            String jobRole,
            String jobDescription,
            Long docId
    ) {
        this(
                companyType,
                interviewStage,
                companyName,
                jobRole,
                jobDescription,
                docId,
                null
        );
    }
}
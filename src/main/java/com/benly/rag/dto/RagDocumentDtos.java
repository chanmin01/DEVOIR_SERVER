package com.benly.rag.dto;

import com.benly.rag.model.RagJobRole;
import com.benly.rag.model.RagSourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class RagDocumentDtos {

    private RagDocumentDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 200)
            String title,

            @NotBlank @Size(max = 2000)
            String sourceUrl,

            @NotNull
            RagSourceType sourceType,

            @Size(max = 100)
            String jobRole,

            @NotBlank @Size(min = 100, max = 24000)
            String content,

            LocalDate publishedOn,

            @NotNull
            LocalDate validUntil
    ) {
    }

    public record Document(
            long id,
            long companyId,
            String title,
            String sourceUrl,
            RagSourceType sourceType,
            String jobRole,
            String content,
            String publishedOn,
            String validUntil,
            String status,
            boolean active,
            String createdAt
    ) {
    }

    public record Summary(
            long id,
            String title,
            RagSourceType sourceType,
            String jobRole,
            String publishedOn,
            String validUntil,
            String status,
            boolean active
    ) {
    }

    public record DocumentPage(
            List<Summary> items,
            int page,
            boolean hasNext
    ) {
    }

    public record CompanyOption(
            String companyCode,
            long companyId,
            String name
    ) {
    }

    public record IndexResponse(
            long documentId,
            String status,
            int chunkCount,
            String model,
            int dimensions
    ) {
    }

    public record SearchRequest(
            @NotNull
            RagJobRole jobRole,

            @NotBlank @Size(max = 500)
            String query
    ) {
    }

    public record Source(
            long chunkId,
            long documentId,
            String title,
            String sourceUrl,
            RagSourceType sourceType,
            String jobRole,
            String publishedOn,
            String validUntil,
            String content,
            double score
    ) {
    }

    public record SearchResponse(
            String status,
            List<Source> items
    ) {
    }
}
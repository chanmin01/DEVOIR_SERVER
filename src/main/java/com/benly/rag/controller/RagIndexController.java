package com.benly.rag.controller;

import com.benly.global.common.ApiResponse;
import com.benly.rag.dto.RagDocumentDtos.*;
import com.benly.rag.model.RagCompany;
import com.benly.rag.service.RagRetrievalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/rag/companies")
public class RagIndexController {

    private final RagRetrievalService service;

    @PostMapping("/{company}/documents/{documentId}/index")
    public ApiResponse<IndexResponse> index(
            @AuthenticationPrincipal Long userId,
            @PathVariable RagCompany company,
            @PathVariable long documentId
    ) {
        return ApiResponse.success(
                "기업 자료 색인을 완료했습니다.",
                service.index(
                        userId,
                        company,
                        documentId
                )
        );
    }

    @PostMapping(
            value = "/{company}/search",
            consumes = "application/json"
    )
    public ApiResponse<SearchResponse> search(
            @AuthenticationPrincipal Long userId,
            @PathVariable RagCompany company,
            @Valid @RequestBody SearchRequest request
    ) {
        return ApiResponse.success(
                "기업 자료 검색을 완료했습니다.",
                service.search(
                        userId,
                        company,
                        request
                )
        );
    }
}
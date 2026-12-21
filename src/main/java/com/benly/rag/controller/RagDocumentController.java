package com.benly.rag.controller;

import com.benly.global.common.ApiResponse;
import com.benly.rag.dto.RagDocumentDtos.*;
import com.benly.rag.model.RagCompany;
import com.benly.rag.service.RagDocumentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/rag/companies")
public class RagDocumentController {

    private final RagDocumentService service;

    @GetMapping
    public ApiResponse<List<CompanyOption>> companies(
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "RAG 기업을 조회했습니다.",
                service.companies(userId)
        );
    }

    @PostMapping(
            value = "/{company}/documents",
            consumes = "application/json"
    )
    public ApiResponse<Document> register(
            @AuthenticationPrincipal Long userId,
            @PathVariable RagCompany company,
            @Valid @RequestBody RegisterRequest request
    ) {
        return ApiResponse.success(
                "기업 자료를 등록했습니다.",
                service.register(
                        userId,
                        company,
                        request
                )
        );
    }

    @GetMapping("/{company}/documents")
    public ApiResponse<DocumentPage> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable RagCompany company,
            @RequestParam(defaultValue = "0") int page
    ) {
        return ApiResponse.success(
                "기업 자료 목록을 조회했습니다.",
                service.list(
                        userId,
                        company,
                        page
                )
        );
    }

    @GetMapping("/{company}/documents/{documentId}")
    public ApiResponse<Document> get(
            @AuthenticationPrincipal Long userId,
            @PathVariable RagCompany company,
            @PathVariable long documentId
    ) {
        return ApiResponse.success(
                "기업 자료를 조회했습니다.",
                service.get(
                        userId,
                        company,
                        documentId
                )
        );
    }

    @DeleteMapping("/{company}/documents/{documentId}")
    public ApiResponse<Void> archive(
            @AuthenticationPrincipal Long userId,
            @PathVariable RagCompany company,
            @PathVariable long documentId
    ) {
        service.archive(
                userId,
                company,
                documentId
        );

        return ApiResponse.success(
                "기업 자료를 검색 대상에서 제외했습니다."
        );
    }
}
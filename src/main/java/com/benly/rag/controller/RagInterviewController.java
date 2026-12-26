package com.benly.rag.controller;

import com.benly.global.common.ApiResponse;
import com.benly.rag.dto.RagInterviewDtos.CompanyOption;
import com.benly.rag.dto.RagInterviewDtos.SourcesResponse;
import com.benly.rag.service.RagInterviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rag")
@RequiredArgsConstructor
public class RagInterviewController {

    private final RagInterviewService service;

    @GetMapping("/companies")
    public ApiResponse<List<CompanyOption>> companies() {
        return ApiResponse.success(
                "면접 기업 목록을 조회했습니다.",
                service.companyOptions()
        );
    }

    @GetMapping("/sessions/{sessionId}/sources")
    public ApiResponse<SourcesResponse> sources(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long sessionId
    ) {
        return ApiResponse.success(
                "면접 참고자료를 조회했습니다.",
                service.sources(
                        userId,
                        sessionId
                )
        );
    }
}
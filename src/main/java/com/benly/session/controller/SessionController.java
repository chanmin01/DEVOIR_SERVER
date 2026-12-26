package com.benly.session.controller;

import com.benly.global.common.ApiResponse;
import com.benly.question.dto.CurrentQuestionResponse;
import com.benly.question.service.QuestionGenerationService;
import com.benly.rag.service.RagSessionCreationService;
import com.benly.session.dto.*;
import com.benly.session.service.SessionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;
    private final QuestionGenerationService questionGenerationService;
    private final RagSessionCreationService creationService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SessionCreateResponse> createSession(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody SessionCreateRequest request
    ) {
        SessionCreateResponse data =
                creationService.create(
                        userId,
                        request
                );

        // 세션과 기업 연결의 트랜잭션이 끝난 뒤 비동기 작업을 시작한다.
        questionGenerationService.generate(
                data.sessionId(),
                request.jobDescription(),
                request.docId()
        );

        return ApiResponse.success(
                "면접관이 면접을 준비하고 있어요.",
                data
        );
    }

    @PostMapping("/{sessionId}/start")
    public ApiResponse<SessionStartResponse> startSession(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "면접을 시작합니다.",
                sessionService.startSession(
                        userId,
                        sessionId
                )
        );
    }

    @GetMapping("/{sessionId}")
    public ApiResponse<SessionDetailResponse> getSession(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "세션을 조회했습니다.",
                sessionService.getSession(
                        userId,
                        sessionId
                )
        );
    }

    @GetMapping("/{sessionId}/generation-status")
    public ApiResponse<GenerationStatusResponse> getGenerationStatus(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "생성 상태를 조회했습니다.",
                sessionService.getGenerationStatus(
                        userId,
                        sessionId
                )
        );
    }

    @PostMapping("/{sessionId}/analyze")
    public ApiResponse<AnalyzeResponse> analyze(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "채점을 요청했습니다.",
                sessionService.analyze(
                        userId,
                        sessionId
                )
        );
    }

    @GetMapping("/{sessionId}/current-question")
    public ApiResponse<CurrentQuestionResponse> getCurrentQuestion(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "현재 질문을 조회했습니다.",
                sessionService.getCurrentQuestion(
                        userId,
                        sessionId
                )
        );
    }

    @PostMapping("/{sessionId}/cancel")
    public ApiResponse<SessionCancelResponse> cancelSession(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal Long userId
    ) {
        return ApiResponse.success(
                "면접을 폐기했습니다.",
                sessionService.cancelSession(
                        userId,
                        sessionId
                )
        );
    }
}
package com.benly.pt.service;

import com.benly.question.client.ClaudeClient;
import com.benly.rag.service.RagInterviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ClaudePtQuestionGenerator
        implements PtQuestionGenerator {

    private final ClaudeClient claude;
    private final RagInterviewService ragInterviewService;

    @Override
    public String generate(PtGenerationPlan plan) {
        String context =
                ragInterviewService.enrichPt(
                        plan.sessionId(),
                        plan.companyId(),
                        plan.context()
                );

        return claude.generatePtQuestion(
                context,
                plan.mainNumber(),
                plan.followUpNumber()
        );
    }
}
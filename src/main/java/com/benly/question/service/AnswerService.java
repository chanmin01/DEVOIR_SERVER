package com.benly.question.service;

import com.benly.question.client.ClaudeClient;
import com.benly.question.client.WhisperClient;
import com.benly.question.dto.AnswerCreateRequest;
import com.benly.question.dto.AnswerResponse;
import com.benly.question.dto.FollowUpResult;
import com.benly.question.entity.Answer;
import com.benly.question.entity.FollowUpStrategy;
import com.benly.question.entity.Question;
import com.benly.question.entity.StrategySet;
import com.benly.rag.service.RagInterviewService;
import com.benly.session.entity.Session;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnswerService {

    private static final int MAX_FOLLOW_UP = 2;

    private final ClaudeClient claudeClient;
    private final WhisperClient whisperClient;
    private final AnswerCommandService answerCommandService;
    private final RagInterviewService ragInterviewService;

    public AnswerResponse submitTextAnswer(
            Long sessionId,
            Long userId,
            AnswerCreateRequest request
    ) {
        Answer saved =
                answerCommandService.saveTextAnswer(
                        sessionId,
                        userId,
                        request
                );

        AnswerResponse.NextAction next =
                decideNextAction(
                        saved.getQuestion(),
                        saved.getQuestion().getSession()
                );

        return AnswerResponse.from(saved, next);
    }

    public AnswerResponse submitAudioAnswer(
            Long sessionId,
            Long userId,
            Long questionId,
            MultipartFile audioFile,
            Integer durationSec
    ) {
        answerCommandService.validateBeforeStt(
                questionId,
                sessionId,
                userId
        );

        String transcript =
                whisperClient.transcribe(audioFile);

        Answer saved =
                answerCommandService.saveAudioAnswer(
                        sessionId,
                        userId,
                        questionId,
                        transcript,
                        durationSec
                );

        AnswerResponse.NextAction next =
                decideNextAction(
                        saved.getQuestion(),
                        saved.getQuestion().getSession()
                );

        return AnswerResponse.from(saved, next);
    }

    private AnswerResponse.NextAction decideNextAction(
            Question question,
            Session session
    ) {
        if (question.getParent() == null) {
            return tryCreateFollowUp(
                    question.getId(),
                    session,
                    1
            );
        }

        Long mainId =
                question.getParent().getId();

        int count =
                answerCommandService.countFollowUps(
                        mainId
                );

        if (count < MAX_FOLLOW_UP) {
            return tryCreateFollowUp(
                    mainId,
                    session,
                    count + 1
            );
        }

        return answerCommandService
                .decideNextMainOrFinish(
                        mainId,
                        session.getId()
                );
    }

    private AnswerResponse.NextAction tryCreateFollowUp(
            Long mainQuestionId,
            Session session,
            int followUpSeq
    ) {
        try {
            String context =
                    answerCommandService.buildContext(
                            mainQuestionId
                    );

            String companyContext =
                    ragInterviewService.currentPrompt(
                            session.getId()
                    );

            if (companyContext != null) {
                context =
                        RagInterviewService.attachText(
                                context,
                                companyContext
                        );
            }

            StrategySet set =
                    StrategySet.resolve(
                            session.getStage()
                    );

            List<FollowUpStrategy> used =
                    answerCommandService.usedStrategies(
                            mainQuestionId
                    );

            FollowUpResult result =
                    claudeClient.generateFollowUp(
                            context,
                            set,
                            used
                    );

            return answerCommandService
                    .saveFollowUpQuestion(
                            session.getId(),
                            mainQuestionId,
                            followUpSeq,
                            result
                    );
        } catch (Exception exception) {
            log.warn(
                    "꼬리질문 생성 실패, 다음 메인으로 진행 mainQuestionId={} exceptionType={}",
                    mainQuestionId,
                    exception.getClass().getSimpleName()
            );

            return answerCommandService
                    .decideNextMainOrFinish(
                            mainQuestionId,
                            session.getId()
                    );
        }
    }

    private AnswerResponse.NextAction decideSkipNextAction(
            Question question,
            Session session
    ) {
        if (question.getParent() == null) {
            return answerCommandService
                    .decideNextMainOrFinish(
                            question.getId(),
                            session.getId()
                    );
        }

        Long mainId =
                question.getParent().getId();

        int count =
                answerCommandService.countFollowUps(
                        mainId
                );

        if (count < MAX_FOLLOW_UP) {
            return tryCreateFollowUp(
                    mainId,
                    session,
                    count + 1
            );
        }

        return answerCommandService
                .decideNextMainOrFinish(
                        mainId,
                        session.getId()
                );
    }

    public AnswerResponse skipQuestion(
            Long sessionId,
            Long userId,
            Long questionId
    ) {
        Answer saved =
                answerCommandService.saveSkip(
                        sessionId,
                        userId,
                        questionId
                );

        AnswerResponse.NextAction next =
                decideSkipNextAction(
                        saved.getQuestion(),
                        saved.getQuestion().getSession()
                );

        return AnswerResponse.from(saved, next);
    }
}
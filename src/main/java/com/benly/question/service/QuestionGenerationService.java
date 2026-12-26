package com.benly.question.service;

import com.benly.document.repository.DocumentRepository;
import com.benly.document.storage.PdfTextExtractor;
import com.benly.document.storage.S3StorageService;
import com.benly.global.exception.BusinessException;
import com.benly.question.client.ClaudeClient;
import com.benly.question.entity.QuestionSourceType;
import com.benly.question.entity.SeedQuestion;
import com.benly.question.repository.SeedQuestionRepository;
import com.benly.rag.exception.RagErrorCode;
import com.benly.rag.service.RagInterviewService;
import com.benly.session.entity.Session;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuestionGenerationService {

    private final ClaudeClient claudeClient;
    private final SeedQuestionRepository seedQuestionRepository;
    private final DocumentRepository documentRepository;
    private final S3StorageService s3StorageService;
    private final PdfTextExtractor pdfTextExtractor;
    private final QuestionGenerationTx generationTx;
    private final RagInterviewService ragInterviewService;

    @Async
    public void generate(
            Long sessionId,
            String jd,
            Long docId
    ) {
        Session session =
                generationTx.markStarted(sessionId)
                        .orElse(null);

        if (session == null) {
            log.warn(
                    "질문 생성 작업을 시작할 수 없음 sessionId={}",
                    sessionId
            );
            return;
        }

        try {
            String companyContext =
                    ragInterviewService.prepareForQa(
                            sessionId,
                            session.getStage()
                    );

            String docText =
                    extractDocumentText(docId);

            GeneratedQuestions generated =
                    generateOrFallback(
                            session,
                            jd,
                            docText,
                            companyContext
                    );

            if (generated.texts().isEmpty()) {
                log.error(
                        "생성된 질문과 시드 질문이 모두 비어 있음 sessionId={}",
                        sessionId
                );

                generationTx.markFailed(sessionId);
                return;
            }

            boolean saved =
                    generationTx.saveQuestions(
                            sessionId,
                            generated.texts(),
                            generated.sourceType()
                    );

            if (!saved) {
                log.warn(
                        "종료되거나 상태가 바뀐 세션의 질문 결과를 버림 sessionId={}",
                        sessionId
                );
            }
        } catch (Exception exception) {
            if (exception instanceof BusinessException business
                    && business.getErrorCode()
                    == RagErrorCode.REQUEST_IN_PROGRESS) {
                log.warn(
                        "다른 근거 준비 작업이 진행 중 sessionId={}",
                        sessionId
                );
                return;
            }

            log.error(
                    "질문 생성 실패 sessionId={} exceptionType={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );

            generationTx.markFailed(sessionId);
        }
    }

    private GeneratedQuestions generateOrFallback(
            Session session,
            String jd,
            String docText,
            String companyContext
    ) {
        try {
            List<String> texts;

            if (companyContext == null) {
                texts = claudeClient.generateQuestions(
                        session.getCompanyType(),
                        session.getStage(),
                        session.getJobTitle(),
                        jd,
                        docText
                );
            } else {
                texts = claudeClient.generateQuestions(
                        session.getCompanyType(),
                        session.getStage(),
                        session.getJobTitle(),
                        jd,
                        docText,
                        companyContext
                );
            }

            if (texts != null && !texts.isEmpty()) {
                return new GeneratedQuestions(
                        texts,
                        QuestionSourceType.CLAUDE
                );
            }
        } catch (Exception exception) {
            log.warn(
                    "Claude 질문 생성 실패, 시드 사용 sessionId={} exceptionType={}",
                    session.getId(),
                    exception.getClass().getSimpleName()
            );
        }

        List<String> seeds =
                seedQuestionRepository
                        .findTop5ByCompanyTypeAndStage(
                                session.getCompanyType(),
                                session.getStage()
                        )
                        .stream()
                        .map(SeedQuestion::getContent)
                        .toList();

        return new GeneratedQuestions(
                seeds,
                QuestionSourceType.SEED_FALLBACK
        );
    }

    private String extractDocumentText(Long docId) {
        if (docId == null) {
            return null;
        }

        try {
            var document =
                    documentRepository
                            .findByIdAndDeletedAtIsNull(docId)
                            .orElse(null);

            if (document == null) {
                return null;
            }

            byte[] pdf =
                    s3StorageService.download(
                            document.getStorageKey()
                    );

            return pdfTextExtractor.extract(pdf);
        } catch (Exception exception) {
            log.warn(
                    "서류 추출 실패, 서류 없이 진행 docId={} exceptionType={}",
                    docId,
                    exception.getClass().getSimpleName()
            );

            return null;
        }
    }

    private record GeneratedQuestions(
            List<String> texts,
            QuestionSourceType sourceType
    ) {
    }
}
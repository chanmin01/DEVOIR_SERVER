package com.benly.rag;

import com.benly.global.exception.BusinessException;
import com.benly.rag.dto.RagDocumentDtos.RegisterRequest;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagSourceType;
import com.benly.rag.support.RagChunker;
import com.benly.rag.support.RagDocumentPolicy;
import com.benly.rag.support.RagVectors;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static com.benly.rag.exception.RagErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;

class RagDocumentPolicyTest {

    private static final LocalDate TODAY =
            LocalDate.of(2026, 12, 20);

    private RegisterRequest request(String role) {
        return new RegisterRequest(
                "공식 자료",
                "https://www.navercorp.com/test?lang=ko#section",
                RagSourceType.SERVICE,
                role,
                "서비스 기능과 이용 흐름에 대한 공식 자료입니다. ".repeat(10),
                TODAY.minusDays(1),
                TODAY.plusDays(90)
        );
    }

    @Test
    void normalizesRoleAndRemovesFragment() {
        var normalized = RagDocumentPolicy.normalize(
                RagCompany.NAVER,
                request("백엔드"),
                TODAY
        );

        assertEquals("BACKEND", normalized.jobRole());

        assertEquals(
                "https://www.navercorp.com/test?lang=ko",
                normalized.sourceUrl()
        );
    }

    @Test
    void rejectsLookalikeDomain() {
        var error = assertThrows(
                BusinessException.class,
                () -> RagDocumentPolicy.normalizeUrl(
                        RagCompany.NAVER,
                        "https://navercorp.com.attacker.example/test"
                )
        );

        assertEquals(
                SOURCE_URL_NOT_ALLOWED,
                error.getErrorCode()
        );
    }

    @Test
    void rejectsHttpAndUserInfo() {
        for (String url : new String[]{
                "http://www.navercorp.com/test",
                "https://user@www.navercorp.com/test"
        }) {
            assertThrows(
                    BusinessException.class,
                    () -> RagDocumentPolicy.normalizeUrl(
                            RagCompany.NAVER,
                            url
                    )
            );
        }
    }

    @Test
    void jobPostingRequiresSpecificRole() {
        var original = request(null);

        var posting = new RegisterRequest(
                original.title(),
                original.sourceUrl(),
                RagSourceType.JOB_POSTING,
                null,
                original.content(),
                original.publishedOn(),
                original.validUntil()
        );

        var error = assertThrows(
                BusinessException.class,
                () -> RagDocumentPolicy.normalize(
                        RagCompany.NAVER,
                        posting,
                        TODAY
                )
        );

        assertEquals(
                JOB_ROLE_REQUIRED,
                error.getErrorCode()
        );
    }

    @Test
    void rejectsExpiredDocument() {
        var original = request(null);

        var expired = new RegisterRequest(
                original.title(),
                original.sourceUrl(),
                original.sourceType(),
                original.jobRole(),
                original.content(),
                null,
                TODAY.minusDays(1)
        );

        var error = assertThrows(
                BusinessException.class,
                () -> RagDocumentPolicy.normalize(
                        RagCompany.NAVER,
                        expired,
                        TODAY
                )
        );

        assertEquals(
                INVALID_DOCUMENT_DATES,
                error.getErrorCode()
        );
    }

    @Test
    void validityChangeCreatesDifferentRevision() {
        var first = request(null);

        var second = new RegisterRequest(
                first.title(),
                first.sourceUrl(),
                first.sourceType(),
                first.jobRole(),
                first.content(),
                first.publishedOn(),
                first.validUntil().plusDays(1)
        );

        assertNotEquals(
                RagDocumentPolicy.revisionHash(first),
                RagDocumentPolicy.revisionHash(second)
        );
    }

    @Test
    void chunksPreserveUnicodeAndOverlap() {
        String content = "가😀".repeat(1000);
        var chunks = RagChunker.split(content);

        assertTrue(chunks.size() > 1);

        for (String chunk : chunks) {
            assertTrue(
                    chunk.codePointCount(0, chunk.length()) <= 800
            );

            for (int point : chunk.codePoints().toArray()) {
                assertFalse(
                        point >= 0xD800 && point <= 0xDFFF
                );
            }
        }

        String first = chunks.getFirst();
        String second = chunks.get(1);

        int overlapStart = first.offsetByCodePoints(
                0,
                first.codePointCount(0, first.length()) - 100
        );

        assertTrue(
                second.startsWith(
                        first.substring(overlapStart)
                )
        );
    }

    @Test
    void cosineHandlesAlignedAndOrthogonalVectors() {
        assertEquals(
                1.0,
                RagVectors.cosine(
                        new double[]{1, 0},
                        new double[]{2, 0}
                ),
                0.000001
        );

        assertEquals(
                0.0,
                RagVectors.cosine(
                        new double[]{1, 0},
                        new double[]{0, 1}
                ),
                0.000001
        );

        assertThrows(
                BusinessException.class,
                () -> RagVectors.cosine(
                        new double[]{0, 0},
                        new double[]{1, 0}
                )
        );
    }

    @Test
    void dotSegmentsProduceSameSourceIdentity() {
        String expected =
                "https://www.navercorp.com/news/item";

        for (String url : new String[]{
                "https://www.navercorp.com/news/item",
                "https://www.navercorp.com/news/./item",
                "https://www.navercorp.com/news/../news/item"
        }) {
            String normalized = RagDocumentPolicy.normalizeUrl(
                    RagCompany.NAVER,
                    url
            );

            assertEquals(expected, normalized);

            assertEquals(
                    RagDocumentPolicy.urlHash(expected),
                    RagDocumentPolicy.urlHash(normalized)
            );
        }
    }

    @Test
    void normalizesPathWithoutChangingRawQuery() {
        String normalized = RagDocumentPolicy.normalizeUrl(
                RagCompany.NAVER,
                "https://www.navercorp.com/news/../news/./item"
                        + "?next=%2Fhome%3Fx%3D1%26y%3D2&lang=ko"
                        + "#section"
        );

        assertEquals(
                "https://www.navercorp.com/news/item"
                        + "?next=%2Fhome%3Fx%3D1%26y%3D2&lang=ko",
                normalized
        );
    }
}
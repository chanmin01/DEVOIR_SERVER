package com.benly.rag.support;

import com.benly.archive.support.CompanyNameNormalizer;
import com.benly.global.exception.BusinessException;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagJobRole;

import java.util.Arrays;
import java.util.Locale;

import static com.benly.rag.exception.RagErrorCode.INVALID_REQUEST;

public final class RagInterviewPolicy {

    public static final int MAX_SOURCES = 3;
    public static final int MAX_SOURCE_CHARACTERS = 600;
    public static final int MAX_TITLE_CHARACTERS = 80;

    private RagInterviewPolicy() {
    }

    public static String companyType(RagCompany company) {
        return switch (company) {
            case SAMSUNG_ELECTRONICS,
                 SK_HYNIX,
                 HYUNDAI_MOTOR -> "BIG_TECH_SW";

            case NAVER,
                 KAKAO,
                 COUPANG -> "SERVICE";

            case KB_BANK,
                 SHINHAN_BANK,
                 MIRAE_ASSET_SECURITIES,
                 KOREA_INVESTMENT_SECURITIES -> "FINANCE_IT";
        };
    }

    public static RagJobRole requireQaRole(String value) {
        String normalized =
                RagJobRole.normalizeDocumentRole(value);

        if (normalized == null) {
            throw new BusinessException(INVALID_REQUEST);
        }

        return RagJobRole.valueOf(normalized);
    }

    public static RagJobRole inferPtRole(String value) {
        String normalized = value == null
                ? ""
                : value.toUpperCase(Locale.ROOT);

        boolean backend =
                normalized.contains("BACKEND")
                        || normalized.contains("백엔드");

        boolean frontend =
                normalized.contains("FRONTEND")
                        || normalized.contains("프론트엔드");

        if (backend == frontend) {
            return RagJobRole.COMMON;
        }

        return backend
                ? RagJobRole.BACKEND
                : RagJobRole.FRONTEND;
    }

    public static RagCompany findCompany(String companyName) {
        String normalized =
                CompanyNameNormalizer.normalize(companyName);

        return Arrays.stream(RagCompany.values())
                .filter(company ->
                        company.getNormalizedNames()
                                .contains(normalized)
                )
                .findFirst()
                .orElse(null);
    }

    public static String clip(String value, int maximum) {
        if (value == null) {
            return "";
        }

        String normalized = value
                .replaceAll("\\s+", " ")
                .strip();

        int length = normalized.codePointCount(
                0,
                normalized.length()
        );

        if (length <= maximum) {
            return normalized;
        }

        int end = normalized.offsetByCodePoints(
                0,
                maximum
        );

        return normalized.substring(0, end);
    }
}
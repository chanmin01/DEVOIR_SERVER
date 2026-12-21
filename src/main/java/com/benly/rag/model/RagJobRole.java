package com.benly.rag.model;

import com.benly.global.exception.BusinessException;

import java.util.Locale;

import static com.benly.rag.exception.RagErrorCode.INVALID_REQUEST;

public enum RagJobRole {

    COMMON,
    BACKEND,
    FRONTEND;

    public static String normalizeDocumentRole(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String normalized = value.strip()
                .toUpperCase(Locale.ROOT)
                .replaceAll("[\\s_-]+", "");

        return switch (normalized) {
            case "COMMON", "공통" -> null;
            case "BACKEND", "백엔드" -> BACKEND.name();
            case "FRONTEND", "프론트엔드" -> FRONTEND.name();
            default -> throw new BusinessException(INVALID_REQUEST);
        };
    }
}
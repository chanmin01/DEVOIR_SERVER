package com.benly.rag.support;

import com.benly.global.exception.BusinessException;
import com.benly.rag.dto.RagDocumentDtos.RegisterRequest;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.model.RagSourceType;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static com.benly.rag.exception.RagErrorCode.*;

public final class RagDocumentPolicy {

    private RagDocumentPolicy() {
    }

    public static RegisterRequest normalize(
            RagCompany company,
            RegisterRequest request,
            LocalDate today
    ) {
        if (request == null
                || request.title() == null
                || request.content() == null
                || request.sourceType() == null
                || request.validUntil() == null) {
            throw new BusinessException(INVALID_REQUEST);
        }

        String title = request.title().strip();

        String content = request.content()
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .strip();

        String role = RagJobRole.normalizeDocumentRole(
                request.jobRole()
        );

        if (title.isBlank()
                || title.length() > 200
                || content.length() < 100
                || content.length() > 24000) {
            throw new BusinessException(INVALID_REQUEST);
        }

        if (request.sourceType() == RagSourceType.JOB_POSTING
                && role == null) {
            throw new BusinessException(JOB_ROLE_REQUIRED);
        }

        if (request.validUntil().isBefore(today)
                || (request.publishedOn() != null
                && (request.publishedOn().isAfter(today)
                || request.publishedOn().isAfter(request.validUntil())))) {
            throw new BusinessException(INVALID_DOCUMENT_DATES);
        }

        return new RegisterRequest(
                title,
                normalizeUrl(company, request.sourceUrl()),
                request.sourceType(),
                role,
                content,
                request.publishedOn(),
                request.validUntil()
        );
    }

    public static String normalizeUrl(
            RagCompany company,
            String value
    ) {
        try {
            if (value == null) {
                throw new IllegalArgumentException();
            }

            URI uri = URI.create(value.strip());

            String host = uri.getHost() == null
                    ? ""
                    : uri.getHost().toLowerCase(Locale.ROOT);

            boolean allowed = company.getAllowedDomains()
                    .stream()
                    .anyMatch(domain ->
                            host.equals(domain)
                                    || host.endsWith("." + domain)
                    );

            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !allowed
                    || uri.getUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                throw new IllegalArgumentException();
            }

            String path = uri.normalize().getRawPath();
            String query = uri.getRawQuery();

            String normalized = URI.create(
                    "https://" + host
                            + (path == null || path.isEmpty() ? "/" : path)
                            + (query == null ? "" : "?" + query)
            ).toASCIIString();

            if (normalized.length() > 2000) {
                throw new IllegalArgumentException();
            }

            return normalized;

        } catch (IllegalArgumentException exception) {
            throw new BusinessException(SOURCE_URL_NOT_ALLOWED);
        }
    }

    public static String urlHash(String url) {
        return HexFormat.of().formatHex(
                digest().digest(
                        url.getBytes(StandardCharsets.UTF_8)
                )
        );
    }

    public static String revisionHash(RegisterRequest request) {
        MessageDigest digest = digest();

        List<String> fields = List.of(
                request.title(),
                request.sourceType().name(),
                Objects.toString(request.jobRole(), ""),
                request.content(),
                Objects.toString(request.publishedOn(), ""),
                request.validUntil().toString()
        );

        for (String field : fields) {
            byte[] bytes = field.getBytes(StandardCharsets.UTF_8);

            digest.update(
                    ByteBuffer.allocate(Integer.BYTES)
                            .putInt(bytes.length)
                            .array()
            );

            digest.update(bytes);
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
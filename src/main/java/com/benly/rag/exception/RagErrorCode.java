package com.benly.rag.exception;

import com.benly.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RagErrorCode implements ErrorCode {

    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "RAG 요청 값이 올바르지 않습니다."),
    SOURCE_URL_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "해당 기업의 공식 HTTPS 출처 URL이 필요합니다."),
    INVALID_DOCUMENT_DATES(HttpStatus.BAD_REQUEST, "게시일 또는 유효기간을 확인해주세요."),
    JOB_ROLE_REQUIRED(HttpStatus.BAD_REQUEST, "채용 공고에는 백엔드 또는 프론트엔드 직무가 필요합니다."),

    USER_UNAVAILABLE(HttpStatus.UNAUTHORIZED, "사용자 인증을 확인해주세요."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "RAG 운영 권한이 필요합니다."),

    COMPANY_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 회사입니다."),
    DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "기업 자료를 찾을 수 없습니다."),

    COMPANY_MAPPING_INVALID(HttpStatus.CONFLICT, "설정한 기업 ID와 기업명이 일치하지 않습니다."),
    DOCUMENT_NOT_ACTIVE(HttpStatus.CONFLICT, "검색에서 제외된 자료입니다."),
    DOCUMENT_EXPIRED(HttpStatus.CONFLICT, "유효기간이 지난 자료입니다."),
    DOCUMENT_SUPERSEDED(HttpStatus.CONFLICT, "더 최신 자료가 등록되어 있습니다. 최신 자료를 색인해주세요."),
    REQUEST_IN_PROGRESS(HttpStatus.CONFLICT, "다른 작업이 진행 중입니다. 잠시 후 다시 요청해주세요."),
    INDEX_VERSION_MISMATCH(HttpStatus.CONFLICT, "기존 색인과 현재 색인 설정이 일치하지 않습니다."),
    SEARCH_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "기업 자료가 초기 검색 처리 한도를 초과했습니다."),

    JSON_ONLY(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "application/json 형식만 지원합니다."),

    INDEX_CORRUPTED(HttpStatus.INTERNAL_SERVER_ERROR, "저장된 색인 데이터를 확인해주세요."),
    EMBEDDING_FAILED(HttpStatus.BAD_GATEWAY, "임베딩 서비스 요청에 실패했습니다."),
    EMBEDDING_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "임베딩 서비스 설정이 필요합니다."),
    EMBEDDING_RATE_LIMITED(HttpStatus.SERVICE_UNAVAILABLE, "임베딩 서비스 요청 한도를 초과했습니다. 잠시 후 다시 시도해주세요.");

    private final HttpStatus status;
    private final String message;
}
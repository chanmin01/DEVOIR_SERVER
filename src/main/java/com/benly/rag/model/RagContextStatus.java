package com.benly.rag.model;

public enum RagContextStatus {

    PENDING,
    PREPARING,
    AVAILABLE,
    EMPTY,
    ERROR,

    // 다음 두 값은 조회 응답에서만 사용한다.
    NOT_REQUESTED,
    WITHDRAWN;

    public boolean finished() {
        return this == AVAILABLE
                || this == EMPTY
                || this == ERROR;
    }
}
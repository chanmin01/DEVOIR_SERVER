package com.benly.rag.exception;

import com.benly.global.common.ApiResponse;
import com.benly.global.exception.BusinessException;
import com.benly.global.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.benly.rag.controller")
public class RagExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(
            BusinessException exception,
            HttpServletRequest request
    ) {
        return error(exception.getErrorCode(), request);
    }

    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiResponse<Void>> invalid(
            Exception exception,
            HttpServletRequest request
    ) {
        return error(RagErrorCode.INVALID_REQUEST, request);
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<ApiResponse<Void>> busy(
            ConcurrencyFailureException exception,
            HttpServletRequest request
    ) {
        return error(RagErrorCode.REQUEST_IN_PROGRESS, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> mediaType(
            HttpMediaTypeNotSupportedException exception,
            HttpServletRequest request
    ) {
        return error(RagErrorCode.JSON_ONLY, request);
    }

    private ResponseEntity<ApiResponse<Void>> error(
            ErrorCode code,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(code.getStatus())
                .body(ApiResponse.error(
                        code.getStatus().value(),
                        code.getMessage(),
                        request.getRequestURI()
                ));
    }
}
package com.example.backendstack.exception;

import com.example.backendstack.dto.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.sql.SQLException;

/**
 * Centralized exception handler that maps failures to safe client messages
 * without exposing SQL errors, stack traces, or internal details.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse.ErrorPayload> handleApiException(ApiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(ApiResponse.error(ex.getMessage(), ex.getCode()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse.ErrorPayload> handleValidation(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String message = fieldError != null && fieldError.getDefaultMessage() != null
                ? fieldError.getDefaultMessage()
                : "Invalid request.";
        return ResponseEntity.badRequest().body(ApiResponse.error(message));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse.ErrorPayload> handleMalformedRequest() {
        return ResponseEntity.badRequest().body(ApiResponse.error("Request rejected."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse.ErrorPayload> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("This action requires permission."));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiResponse.ErrorPayload> handleDataAccess(DataAccessException ex) {
        String sqlState = extractSqlState(ex);
        Throwable root = ex.getMostSpecificCause();
        log.error("Database request failed (SQLState={}, cause={})",
                sqlState != null ? sqlState : ex.getClass().getSimpleName(),
                root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName());

        if ("42501".equals(sqlState)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("This action requires permission."));
        }
        if ("23505".equals(sqlState)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.error("Resource conflict."));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error("Database service is temporarily unavailable. Please try again shortly."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse.ErrorPayload> handleUnexpected(Exception ex) {
        log.error("Unhandled request error: {}", ex.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Internal server error."));
    }

    public static String extractSqlState(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SQLException sqlEx) {
                return sqlEx.getSQLState();
            }
            cur = cur.getCause();
        }
        return null;
    }
}

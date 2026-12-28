package com.example.backendstack.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Standard JSON response envelope matching the BackendStack frontend contract:
 * {@code { "success": true, "data": ... }} or {@code { "success": false, "error": "..." }}.
 */
public final class ApiResponse {

    private ApiResponse() {
    }

    public static <T> SuccessPayload<T> ok(T data) {
        return new SuccessPayload<>(true, data);
    }

    public static ErrorPayload error(String message) {
        return new ErrorPayload(false, message, null);
    }

    public static ErrorPayload error(String message, String code) {
        return new ErrorPayload(false, message, code);
    }

    public record SuccessPayload<T>(boolean success, T data) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ErrorPayload(boolean success, String error, String code) {
    }
}

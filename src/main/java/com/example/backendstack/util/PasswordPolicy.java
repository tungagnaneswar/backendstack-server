package com.example.backendstack.util;

import com.example.backendstack.exception.ApiException;
import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
    private PasswordPolicy() {}

    // Apply the new minimum only when setting a password. Existing accounts can still sign in.
    public static void requireNewPassword(String password) {
        if (!fitsBcrypt(password) || password.isBlank() || password.codePointCount(0, password.length()) < 15) {
            throw ApiException.badRequest("Use at least 15 characters and at most 72 UTF-8 bytes.");
        }
    }

    public static boolean fitsBcrypt(String password) {
        return password != null && !password.isEmpty() && password.length() <= 72
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}

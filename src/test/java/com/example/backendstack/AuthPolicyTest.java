package com.example.backendstack;

import com.example.backendstack.exception.ApiException;
import com.example.backendstack.util.PasswordPolicy;
import com.example.backendstack.util.RateLimiterUtil;
import org.junit.jupiter.api.Test;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class AuthPolicyTest {
    @Test
    void newPasswordUsesUnicodeCodePointsAndUtf8ByteLimit() {
        assertThrows(ApiException.class, () -> PasswordPolicy.requireNewPassword("a".repeat(14)));
        assertThrows(ApiException.class, () -> PasswordPolicy.requireNewPassword(" ".repeat(15)));
        assertThrows(ApiException.class, () -> PasswordPolicy.requireNewPassword("🍎".repeat(10)));
        assertDoesNotThrow(() -> PasswordPolicy.requireNewPassword("🍎".repeat(18)));
        assertThrows(ApiException.class, () -> PasswordPolicy.requireNewPassword("🍎".repeat(19)));
        assertTrue(PasswordPolicy.fitsBcrypt("legacy-pass"));
    }

    @Test
    void limitsAreIndependentForEachKeyAndOperation() {
        RateLimiterUtil limiter = new RateLimiterUtil();
        Duration window = Duration.ofMinutes(1);
        assertFalse(limiter.isLimited("one", "a", window, 1));
        assertTrue(limiter.isLimited("one", "a", window, 1));
        assertFalse(limiter.isLimited("two", "a", window, 1));
        assertFalse(limiter.isLimited("one", "b", window, 1));
    }
}

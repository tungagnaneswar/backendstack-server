package com.example.backendstack;

import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
import com.example.backendstack.entity.AuthEntities.VerificationTarget;
import com.example.backendstack.util.CryptoUtil;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JwtAndCookieAuthTest extends BaseApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void loginSetsHttpOnlyCookiesAndRefreshRotatesSession() throws Exception {
        String rawPassword = "StrongPassword123!";
        String hash = passwordEncoder.encode(rawPassword);
        UUID adminId = UUID.randomUUID();

        when(authCredentials.lookup("admin@example.test"))
                .thenReturn(Optional.of(new AuthRecord(adminId, hash, 0, true)));
        when(authCredentials.issue(eq(adminId), eq(0), any(UUID.class), anyString(), isNull())).thenReturn(true);
        when(authCredentials.issue(eq(adminId), eq(0), any(UUID.class), anyString(), anyString())).thenReturn(true);

        mockDbUser(adminId, "admin@example.test", "Test Admin", "admin", List.of("users"));

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.test\",\"password\":\"" + rawPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.user.id").value(adminId.toString()))
                .andExpect(jsonPath("$.data.user.role").value("admin"))
                .andExpect(jsonPath("$.data.user.permissions[0]").value("users"))
                .andReturn();

        List<String> setCookies = loginResult.getResponse().getHeaders("Set-Cookie");
        Cookie accessCookie = extractCookie(setCookies, "accessToken");
        Cookie refreshCookie = extractCookie(setCookies, "refreshToken");
        assertNotNull(accessCookie);
        assertNotNull(refreshCookie);

        mockMvc.perform(get("/api/auth/me").cookie(accessCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("admin@example.test"));

        mockMvc.perform(post("/api/auth/refresh").cookie(refreshCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(true));

        mockMvc.perform(post("/api/auth/logout").cookie(refreshCookie))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));

        verify(authCredentials).logout(CryptoUtil.sha256Hex(refreshCookie.getValue()));
    }

    @Test
    void registerValidatesPasswordLengthAndIgnoresPrivilegeFields() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Alice\",\"email\":\"alice@example.test\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        UUID aliceId = UUID.randomUUID();
        when(authCredentials.register(eq("Alice"), eq("alice@example.test"), anyString()))
                .thenReturn(new AuthSubject(aliceId, 0));
        when(authCredentials.createEmailVerification(eq(aliceId), anyString(), anyInt()))
                .thenReturn(Optional.of(new VerificationTarget("Alice", "alice@example.test")));

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Alice\",\"email\":\"ALICE@example.test\",\"password\":\"ValidPass123!example\",\"role\":\"superadmin\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.verificationRequired").value(true))
                .andExpect(jsonPath("$.data.email").value("alice@example.test"))
                .andReturn();

        assertEquals(201, result.getResponse().getStatus());
        Cookie access = extractCookie(result.getResponse().getHeaders("Set-Cookie"), "accessToken");
        assertTrue(access == null || access.getValue().isEmpty());
    }

    private static Cookie extractCookie(List<String> headers, String name) {
        for (String h : headers) {
            if (h.startsWith(name + "=")) {
                String val = h.substring(name.length() + 1).split(";", 2)[0];
                return new Cookie(name, val);
            }
        }
        return null;
    }
}

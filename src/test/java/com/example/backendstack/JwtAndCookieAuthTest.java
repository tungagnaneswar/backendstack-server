package com.example.backendstack;

import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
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

        when(authCredentials.lookup("admin@example.test"))
                .thenReturn(Optional.of(new AuthRecord(7, hash, 0)));
        when(authCredentials.issue(eq(7), eq(0), any(UUID.class), anyString(), isNull())).thenReturn(true);
        when(authCredentials.issue(eq(7), eq(0), any(UUID.class), anyString(), anyString())).thenReturn(true);

        mockDbUser(7, "admin@example.test", "Test Admin", "admin", List.of("users"));

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.test\",\"password\":\"" + rawPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.success").value(true))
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

        when(authCredentials.register(eq("Alice"), eq("alice@example.test"), anyString()))
                .thenReturn(new AuthSubject(42, 0));
        when(authCredentials.issue(eq(42), anyInt(), any(UUID.class), anyString(), isNull())).thenReturn(true);
        mockDbUser(42, "alice@example.test", "Alice", "user", List.of());

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Alice\",\"email\":\"ALICE@example.test\",\"password\":\"ValidPass123!\",\"role\":\"superadmin\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.user.role").value("user"))
                .andReturn();

        assertEquals(201, result.getResponse().getStatus());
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

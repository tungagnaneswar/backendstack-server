package com.example.backendstack;

import com.example.backendstack.config.AppProperties;
import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
import com.example.backendstack.entity.AuthEntities.VerificationAccountTarget;
import com.example.backendstack.entity.AuthEntities.VerificationTarget;
import com.example.backendstack.entity.AuthEntities.VerifiedAccount;
import com.example.backendstack.service.email.EmailService;
import com.example.backendstack.service.email.EmailTemplateBuilder;
import com.example.backendstack.util.CryptoUtil;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EmailVerificationAndResetTest extends BaseApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EmailTemplateBuilder templateBuilder;

    @MockitoSpyBean
    private EmailService emailService;

    @Test
    void signupHashesVerificationTokenInDbAndBlocksUnverifiedLoginWithoutLeakingWrongPassword() throws Exception {
        UUID userId = UUID.randomUUID();
        String rawPass = "StrongPass123!example";
        String passHash = passwordEncoder.encode(rawPass);

        when(authCredentials.register(eq("Bob"), eq("bob@example.test"), anyString()))
                .thenReturn(new AuthSubject(userId, 0));
        when(authCredentials.createEmailVerification(eq(userId), anyString(), eq(1440)))
                .thenReturn(Optional.of(new VerificationTarget("Bob", "bob@example.test")));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bob\",\"email\":\"BOB@example.test\",\"password\":\"" + rawPass + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.verificationRequired").value(true))
                .andExpect(jsonPath("$.data.email").value("bob@example.test"));

        ArgumentCaptor<String> dbHashCaptor = ArgumentCaptor.forClass(String.class);
        verify(authCredentials).createEmailVerification(eq(userId), dbHashCaptor.capture(), eq(1440));

        ArgumentCaptor<String> emailTokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendSignupVerification(eq("bob@example.test"), eq("Bob"), emailTokenCaptor.capture(), eq(1440));

        String rawEmailToken = emailTokenCaptor.getValue();
        String storedHash = dbHashCaptor.getValue();
        assertNotEquals(rawEmailToken, storedHash);
        assertEquals(CryptoUtil.sha256Hex(rawEmailToken), storedHash);

        when(authCredentials.lookup("bob@example.test"))
                .thenReturn(Optional.of(new AuthRecord(userId, passHash, 0, false)));

        // Wrong password still returns 401 so unverified status is not leaked
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@example.test\",\"password\":\"WrongPassword!\"}"))
                .andExpect(status().isUnauthorized());

        // Right password while unverified returns 403 EMAIL_NOT_VERIFIED
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@example.test\",\"password\":\"" + rawPass + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

        // Malformed or unknown verification tokens return 400
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"short\"}"))
                .andExpect(status().isBadRequest());

        when(authCredentials.verifyEmailToken(storedHash))
                .thenReturn(Optional.of(new VerifiedAccount(userId, "bob@example.test")));

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawEmailToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified").value(true))
                .andExpect(jsonPath("$.data.email").value("bob@example.test"));
    }

    @Test
    void duplicateSignupReturnsTheSamePublicInstructionsWithoutReplacingCredentials() throws Exception {
        when(authCredentials.register(eq("Sam"), eq("sam@example.test"), anyString()))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("duplicate",
                        new java.sql.SQLException("duplicate", "23505")));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sam","email":" Sam@example.test ","password":"a longer test phrase"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.verificationRequired").value(true))
                .andExpect(jsonPath("$.data.email").value("sam@example.test"))
                .andExpect(header().doesNotExist("Set-Cookie"));
        verify(authCredentials, never()).createEmailVerification(any(), anyString(), anyInt());
        verify(emailService, never()).sendSignupVerification(any(), any(), any(), anyInt());
    }

    @Test
    void registrationNeedsAPersistedVerificationLinkBeforeMailIsSent() throws Exception {
        when(authCredentials.register(eq("Alex"), eq("alex@example.test"), anyString()))
                .thenReturn(new AuthSubject(UUID.randomUUID(), 0));
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Alex","email":"alex@example.test","password":"a longer test phrase"}
                                """))
                .andExpect(status().isServiceUnavailable());
        verify(emailService, never()).sendSignupVerification(any(), any(), any(), anyInt());
    }

    @Test
    void forgotAndResetPasswordPreventEnumerationAndRotateHashedTokenAndPassword() throws Exception {
        // Unknown email still returns generic 200 without sending any email
        when(authCredentials.createPasswordReset(eq("missing@example.test"), anyString(), eq(30), any()))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@example.test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(emailService, never()).sendPasswordReset(eq("missing@example.test"), any(), any(), anyInt());

        UUID userId = UUID.randomUUID();
        when(authCredentials.createPasswordReset(eq("reset@example.test"), anyString(), eq(30), any()))
                .thenReturn(Optional.of(new VerificationAccountTarget(userId, "Reset User", "reset@example.test")));

        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"reset@example.test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        ArgumentCaptor<String> dbHashCaptor = ArgumentCaptor.forClass(String.class);
        verify(authCredentials).createPasswordReset(eq("reset@example.test"), dbHashCaptor.capture(), eq(30), any());

        ArgumentCaptor<String> rawResetCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordReset(eq("reset@example.test"), eq("Reset User"), rawResetCaptor.capture(), eq(30));

        String rawResetToken = rawResetCaptor.getValue();
        String expectedHash = CryptoUtil.sha256Hex(rawResetToken);
        assertEquals(expectedHash, dbHashCaptor.getValue());

        // Weak password rejected before token check
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawResetToken + "\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());

        when(authCredentials.resetPasswordWithToken(eq(expectedHash), anyString())).thenReturn(true);

        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawResetToken + "\",\"password\":\"NewSecurePass99!\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")))
                .andExpect(jsonPath("$.success").value(true));

        ArgumentCaptor<String> nextHashCaptor = ArgumentCaptor.forClass(String.class);
        verify(authCredentials).resetPasswordWithToken(eq(expectedHash), nextHashCaptor.capture());
        assertNotEquals("NewSecurePass99!", nextHashCaptor.getValue());
        assertTrue(passwordEncoder.matches("NewSecurePass99!", nextHashCaptor.getValue()));
    }

    @Test
    void emailTemplatesEscapeHtmlAndResolveDevVsProdFrontendUrls() {
        var msg = templateBuilder.buildSignupVerification(
                "xss@example.test",
                "<script>alert(1)</script>",
                "http://localhost:3000/verify-email?token=abc",
                1440
        );
        assertFalse(msg.htmlBody().contains("<script>"));
        assertTrue(msg.htmlBody().contains("&lt;script&gt;"));

        AppProperties devProps = new AppProperties(
                "development", false, "https://javabackendstack.vercel.app, http://localhost:3000",
                null, null, null, null, null, null,
                new AppProperties.Email("brevo", "from@test.com", "BS", "", "k", "", "", 1440, 30, 5000)
        );
        assertEquals("http://localhost:3000", devProps.resolveFrontendBaseUrl());

        AppProperties prodProps = new AppProperties(
                "production", false, "https://javabackendstack.vercel.app, http://localhost:3000",
                null, null, null, null, null, null,
                new AppProperties.Email("brevo", "from@test.com", "BS", "", "k", "", "", 1440, 30, 5000)
        );
        assertEquals("https://javabackendstack.vercel.app", prodProps.resolveFrontendBaseUrl());
    }
}

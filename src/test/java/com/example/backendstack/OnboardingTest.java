package com.example.backendstack;

import com.example.backendstack.entity.AuthEntities.AuthRecord;
import com.example.backendstack.entity.AuthEntities.AuthSubject;
import com.example.backendstack.entity.AuthEntities.VerificationTarget;
import com.example.backendstack.repository.UserOnboardingRepository.OnboardingRecord;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OnboardingTest extends BaseApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void onboardingEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/onboarding"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/onboarding")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"experienceStage\":\"early_dev\",\"primaryTrack\":\"java\",\"preferredPersonalityId\":\"friendly_conversational\",\"dailyGoalMinutes\":30}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void putOnboardingRejectsMissingOrInvalidRequiredFields() throws Exception {
        Cookie accessCookie = signInUser(UUID.randomUUID(), "learner@example.test", "Learner");

        mockMvc.perform(put("/api/onboarding").cookie(accessCookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(put("/api/onboarding")
                        .cookie(accessCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"experienceStage\":\"early_dev\",\"preferredPersonalityId\":\"friendly_conversational\",\"dailyGoalMinutes\":30}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/onboarding")
                        .cookie(accessCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"experienceStage\":\"early_dev\",\"primaryTrack\":\"java\",\"preferredPersonalityId\":\"friendly_conversational\",\"dailyGoalMinutes\":25}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/onboarding")
                        .cookie(accessCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"experienceStage\":\"early_dev\",\"primaryTrack\":\"java\",\"preferredPersonalityId\":\"unknown_style\",\"dailyGoalMinutes\":30}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onboardingFlowPersistsChoicesAndUpdatesAuthCompletedFlag() throws Exception {
        UUID learnerId = UUID.randomUUID();
        when(authCredentials.register(eq("New Learner"), eq("newlearner@example.test"), anyString()))
                .thenReturn(new AuthSubject(learnerId, 0));
        when(authCredentials.createEmailVerification(eq(learnerId), anyString(), anyInt()))
                .thenReturn(Optional.of(new VerificationTarget("New Learner", "newlearner@example.test")));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Learner\",\"email\":\"newlearner@example.test\",\"password\":\"ValidPass123!example\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.verificationRequired").value(true));

        when(userOnboardingRepository.findByUserId(learnerId)).thenReturn(Optional.empty());
        Cookie accessCookie = signInUser(learnerId, "newlearner@example.test", "New Learner");

        mockMvc.perform(get("/api/onboarding").cookie(accessCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completed").value(false))
                .andExpect(jsonPath("$.data.preferredPersonalityId").value("friendly_conversational"));

        Instant completedAt = Instant.parse("2026-01-01T00:00:00Z");
        OnboardingRecord saved = new OnboardingRecord(
                "early_dev", "databases", "friendly_mentor", 30, completedAt
        );
        when(userOnboardingRepository.save(learnerId, "early_dev", "databases", "friendly_mentor", 30))
                .thenReturn(saved);

        mockMvc.perform(put("/api/onboarding")
                        .cookie(accessCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"experienceStage\":\"early_dev\",\"primaryTrack\":\"databases\",\"preferredPersonalityId\":\"friendly_mentor\",\"dailyGoalMinutes\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.completed").value(true))
                .andExpect(jsonPath("$.data.experienceStage").value("early_dev"))
                .andExpect(jsonPath("$.data.primaryTrack").value("databases"))
                .andExpect(jsonPath("$.data.preferredPersonalityId").value("friendly_mentor"))
                .andExpect(jsonPath("$.data.dailyGoalMinutes").value(30))
                .andExpect(jsonPath("$.data.recommendedHref").value("/courses/databases/introduction-to-sql-databases"));

        when(userOnboardingRepository.findByUserId(learnerId)).thenReturn(Optional.of(saved));

        mockMvc.perform(get("/api/auth/me").cookie(accessCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(learnerId.toString()))
                .andExpect(jsonPath("$.data.onboardingCompleted").value(true));

        String rawPassword = "ValidPass123!example";
        when(authCredentials.lookup("newlearner@example.test"))
                .thenReturn(Optional.of(new AuthRecord(learnerId, passwordEncoder.encode(rawPassword), 0, true)));
        when(authCredentials.issue(eq(learnerId), eq(0), any(UUID.class), anyString(), isNull())).thenReturn(true);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"newlearner@example.test\",\"password\":\"" + rawPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.onboardingCompleted").value(true));
    }

    @Test
    void learnersNeedSetupForPracticeButCanPreviewVoicesFirst() throws Exception {
        UUID id = UUID.randomUUID();
        Cookie learner = signInUser(id, "setup@example.test", "Learner");
        mockMvc.perform(get("/api/interview/voice/personalities").cookie(learner))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/interview/voice/sessions").cookie(learner)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/learning/interviews").cookie(learner).header("X-Account-Id", id.toString()))
                .andExpect(status().isForbidden());

        when(userOnboardingRepository.findByUserId(id)).thenReturn(Optional.of(
                new OnboardingRecord("interview_prep", "practice", "professional", 15, Instant.now())));
        mockMvc.perform(post("/api/interview/voice/sessions").cookie(learner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"personalityId\":\"professional\",\"question\":\"Explain hashing.\",\"category\":\"Algorithms\"}"))
                .andExpect(status().isOk());
    }

    private Cookie signInUser(UUID id, String email, String name) throws Exception {
        String rawPassword = "StrongPassword123!";
        when(authCredentials.lookup(email))
                .thenReturn(Optional.of(new AuthRecord(id, passwordEncoder.encode(rawPassword), 0, true)));
        when(authCredentials.issue(eq(id), eq(0), any(UUID.class), anyString(), isNull())).thenReturn(true);
        mockDbUser(id, email, name, "user", List.of());

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + rawPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.onboardingCompleted").value(false))
                .andReturn();

        Cookie access = extractAccessCookie(result.getResponse().getHeaders("Set-Cookie"));
        assertNotNull(access);
        return access;
    }

    private static Cookie extractAccessCookie(List<String> headers) {
        for (String h : headers) {
            if (h.startsWith("accessToken=")) {
                String val = h.substring("accessToken=".length()).split(";", 2)[0];
                return new Cookie("accessToken", val);
            }
        }
        return null;
    }
}

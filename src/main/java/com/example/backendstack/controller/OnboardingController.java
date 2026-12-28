package com.example.backendstack.controller;

import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.OnboardingDtos.OnboardingResponse;
import com.example.backendstack.dto.OnboardingDtos.SaveOnboardingRequest;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.OnboardingService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated learner onboarding preferences and completion state ({@code /api/onboarding}).
 */
@RestController
@RequestMapping("/api/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

    private final OnboardingService onboardingService;

    @GetMapping
    public ApiResponse.SuccessPayload<OnboardingResponse> getOnboarding(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ApiResponse.ok(onboardingService.getForUser(user.id()));
    }

    @PutMapping
    public ApiResponse.SuccessPayload<OnboardingResponse> saveOnboarding(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) SaveOnboardingRequest request
    ) {
        return ApiResponse.ok(onboardingService.saveForUser(user.id(), request));
    }
}

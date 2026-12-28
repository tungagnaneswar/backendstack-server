package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.ProfileDtos.ProfileResponse;
import com.example.backendstack.dto.ProfileDtos.ProfileUpdateRequest;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.ProfileService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated profile endpoints ({@code /api/profile/me}).
 */
@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

    @GetMapping("/me")
    public ApiResponse.SuccessPayload<ProfileResponse> getProfile(@AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(profileService.getOrCreateProfile(user.id()));
    }

    @PostMapping("/me/update")
    public ApiResponse.SuccessPayload<ProfileResponse> updateProfile(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) ProfileUpdateRequest request
    ) {
        return ApiResponse.ok(profileService.updateProfile(user.id(), request));
    }
}

package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.ProfileDtos.ProfileResponse;
import com.example.backendstack.dto.ProfileDtos.ProfileUpdateRequest;
import com.example.backendstack.entity.User;
import com.example.backendstack.entity.UserProfile;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.mapper.ProfileMapper;
import com.example.backendstack.repository.UserProfileRepository;
import com.example.backendstack.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.stream.Stream;

/**
 * Manages learner profile settings, preferences, and notification toggles via Spring Data JPA.
 */
@Service
@RequiredArgsConstructor
public class ProfileService {

    private final UserProfileRepository userProfileRepository;
    private final UserRepository userRepository;
    private final ProfileMapper profileMapper;

    @Transactional
    public ProfileResponse getOrCreateProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.serviceUnavailable("Unable to access profile."));
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserProfile created = new UserProfile();
                    created.setUserId(userId);
                    return userProfileRepository.save(created);
                });
        return profileMapper.toProfileResponse(profile, user);
    }

    @Transactional
    public ProfileResponse updateProfile(UUID userId, ProfileUpdateRequest request) {
        ProfileUpdateRequest safeReq = request != null
                ? request : new ProfileUpdateRequest(null, null, null, null, null, null, null);

        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserProfile created = new UserProfile();
                    created.setUserId(userId);
                    return created;
                });

        if (safeReq.phone() != null) {
            profile.setPhone(safeReq.phone());
        }
        if (safeReq.bio() != null) {
            profile.setBio(safeReq.bio());
        }
        if (safeReq.avatarUrl() != null) {
            profile.setAvatarUrl(safeReq.avatarUrl());
        }
        if (safeReq.preferences() != null) {
            profile.setPreferences(safeReq.preferences());
        }
        if (safeReq.notifications() != null) {
            profile.setNotifications(safeReq.notifications());
        }

        UserProfile saved = userProfileRepository.save(profile);

        if (safeReq.firstName() != null || safeReq.lastName() != null) {
            String first = safeReq.firstName() != null ? safeReq.firstName().trim() : "";
            String last = safeReq.lastName() != null ? safeReq.lastName().trim() : "";
            String fullName = Stream.of(first, last)
                    .filter(s -> !s.isEmpty())
                    .reduce((a, b) -> a + " " + b)
                    .orElse("");
            if (!fullName.isEmpty()) {
                userRepository.updateDisplayName(userId, fullName);
            }
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.serviceUnavailable("Unable to access profile."));
        return profileMapper.toProfileResponse(saved, user);
    }
}

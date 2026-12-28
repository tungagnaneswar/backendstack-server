package com.example.backendstack.mapper;

import com.example.backendstack.dto.AuthDtos.UserResponse;
import com.example.backendstack.dto.ProfileDtos.ProfileResponse;
import com.example.backendstack.entity.User;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.entity.UserProfile;
import org.springframework.stereotype.Component;

/**
 * Maps {@link User} and {@link UserProfile} JPA entities to principals and DTOs.
 */
@Component
public class ProfileMapper {

    public UserPrincipal toPrincipal(User user) {
        return new UserPrincipal(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole(),
                user.getPermissions(),
                user.getCreatedAt()
        );
    }

    public UserResponse toUserResponse(UserPrincipal principal) {
        return new UserResponse(
                principal.id(),
                principal.email(),
                principal.name(),
                principal.role(),
                principal.permissions(),
                principal.createdAt()
        );
    }

    public ProfileResponse toProfileResponse(UserProfile profile, User user) {
        String fullName = user.getName();
        String firstName = "";
        String lastName = "";
        if (fullName != null && !fullName.isBlank()) {
            String[] parts = fullName.trim().split("\\s+", 2);
            firstName = parts[0];
            lastName = parts.length > 1 ? parts[1] : "";
        }

        return new ProfileResponse(
                profile.getId(),
                profile.getUserId(),
                profile.getPhone(),
                profile.getBio(),
                profile.getAvatarUrl(),
                profile.getPreferences(),
                profile.getNotifications(),
                profile.getCreatedAt(),
                profile.getUpdatedAt(),
                firstName,
                lastName,
                user.getEmail(),
                user.getRole()
        );
    }
}

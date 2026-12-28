package com.example.backendstack.security;

import com.example.backendstack.constants.SecurityConstants;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Authorization evaluator referenced from {@code @PreAuthorize} expressions as {@code @perm}.
 */
@Service("perm")
public class PermissionService {

    public boolean has(String permission) {
        if (!SecurityConstants.PERMISSION_SET.contains(permission)) {
            throw new IllegalArgumentException("Unknown permission: " + permission);
        }
        UserPrincipal user = currentUser();
        return user != null && isAllowed(user, permission);
    }

    public boolean isAllowed(UserPrincipal user, String permission) {
        if (user.isSuperadmin()) {
            return true;
        }
        if (!user.isAdmin() || user.permissions() == null) {
            return false;
        }
        return user.permissions().contains(permission)
                || (SecurityConstants.COLLECTION_SET.contains(permission) && user.permissions().contains("content"));
    }

    public boolean anyContent() {
        UserPrincipal user = currentUser();
        if (user == null) {
            return false;
        }
        return SecurityConstants.COLLECTIONS.stream().anyMatch(name -> isAllowed(user, name));
    }

    public boolean superadmin() {
        UserPrincipal user = currentUser();
        return user != null && user.isSuperadmin();
    }

    private static UserPrincipal currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal user) {
            return user;
        }
        return null;
    }
}

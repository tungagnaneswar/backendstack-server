package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.AdminDtos.AccessChangedResponse;
import com.example.backendstack.dto.AdminDtos.AccessPageResponse;
import com.example.backendstack.dto.AdminDtos.UpdateAccessRequest;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.AdminService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Superadmin and admin reporting endpoints under {@code /api/learning/admin}.
 */
@RestController
@RequestMapping("/api/learning/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    @GetMapping("/access")
    @PreAuthorize("@perm.superadmin()")
    public ApiResponse.SuccessPayload<AccessPageResponse> listAccess(
            @RequestParam(name = "before", defaultValue = "2147483648") long before
    ) {
        return ApiResponse.ok(adminService.listAccessAccounts(before));
    }

    @PutMapping("/access/{id}")
    @PreAuthorize("@perm.superadmin()")
    public ApiResponse.SuccessPayload<AccessChangedResponse> updateAccess(
            @AuthenticationPrincipal UserPrincipal actor,
            @PathVariable int id,
            @RequestBody(required = false) UpdateAccessRequest request
    ) {
        return ApiResponse.ok(adminService.updateAccess(actor.id(), id, request));
    }

    @GetMapping("/audit")
    @PreAuthorize("@perm.superadmin()")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> audit() {
        return ApiResponse.ok(adminService.getAuditLog());
    }

    @GetMapping("/users")
    @PreAuthorize("@perm.has('users')")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> users() {
        return ApiResponse.ok(adminService.getUsers());
    }

    @GetMapping("/learning")
    @PreAuthorize("@perm.has('analytics')")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> learningReport() {
        return ApiResponse.ok(adminService.getLearningReport());
    }

    @GetMapping("/lessons")
    @PreAuthorize("@perm.has('analytics')")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> lessonReport() {
        return ApiResponse.ok(adminService.getLessonReport());
    }

    @GetMapping("/analytics")
    @PreAuthorize("@perm.has('analytics')")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> analytics() {
        return ApiResponse.ok(adminService.getAnalytics());
    }

    @GetMapping("/contact")
    @PreAuthorize("@perm.has('users')")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> contact() {
        return ApiResponse.ok(adminService.getContactMessages());
    }
}

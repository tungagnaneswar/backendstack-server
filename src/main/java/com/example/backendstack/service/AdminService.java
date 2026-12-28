package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.constants.SecurityConstants;
import com.example.backendstack.dto.AdminDtos.AccessAccountResponse;
import com.example.backendstack.dto.AdminDtos.AccessChangedResponse;
import com.example.backendstack.dto.AdminDtos.AccessPageResponse;
import com.example.backendstack.dto.AdminDtos.UpdateAccessRequest;
import com.example.backendstack.entity.User;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.mapper.AdminMapper;
import com.example.backendstack.repository.AdminAuditLogRepository;
import com.example.backendstack.repository.ContactMessageRepository;
import com.example.backendstack.repository.UserRepository;
import com.example.backendstack.util.ValidationUtil;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Business logic for superadmin account access management and administrative reports.
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository userRepository;
    private final AdminAuditLogRepository auditLogRepository;
    private final ContactMessageRepository contactMessageRepository;
    private final AdminMapper adminMapper;

    @Transactional(readOnly = true)
    public AccessPageResponse listAccessAccounts(String beforeRaw) {
        List<User> list;
        if (beforeRaw == null || beforeRaw.isBlank()) {
            list = userRepository.findFirstAccessPage();
        } else {
            UUID before = ValidationUtil.parseUuid(beforeRaw);
            if (before == null) {
                throw ApiException.badRequest("Invalid request.");
            }
            list = userRepository.findAccessPageBefore(before);
        }
        boolean more = list.size() > 50;
        List<AccessAccountResponse> accounts = (more ? list.subList(0, 50) : list).stream()
                .map(adminMapper::toAccessAccountResponse)
                .toList();
        return new AccessPageResponse(SecurityConstants.ALL_PERMISSIONS, accounts, more);
    }

    @Transactional
    public AccessChangedResponse updateAccess(UUID actorId, String rawTargetId, UpdateAccessRequest request) {
        UUID targetId = ValidationUtil.parseUuid(rawTargetId);
        if (targetId == null || Objects.equals(targetId, actorId) || request == null) {
            throw ApiException.badRequest("Invalid request.");
        }
        Integer version = request.version();
        if (version == null || version < 0 || version == Integer.MAX_VALUE) {
            throw ApiException.badRequest("Invalid request.");
        }
        String role = request.role();
        if (!"user".equals(role) && !"admin".equals(role)) {
            throw ApiException.badRequest("Invalid request.");
        }
        if (request.suspended() == null || request.permissions() == null) {
            throw ApiException.badRequest("Invalid request.");
        }

        List<String> grants = request.permissions();
        if (grants.size() > SecurityConstants.ALL_PERMISSIONS.size()
                || grants.stream().anyMatch(g -> g == null || !SecurityConstants.ALL_PERMISSIONS.contains(g))
                || new HashSet<>(grants).size() != grants.size()) {
            throw ApiException.badRequest("Invalid request.");
        }
        if (!"admin".equals(role) && !grants.isEmpty()) {
            throw ApiException.badRequest("Invalid request.");
        }

        Boolean changed = userRepository.setAccess(
                targetId, version, role, grants.toArray(String[]::new), request.suspended());
        if (!Boolean.TRUE.equals(changed)) {
            throw ApiException.conflict("Account protected or changed. Reload and try again.");
        }
        return new AccessChangedResponse(true);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAuditLog() {
        return auditLogRepository.findByOrderByCreatedAtDesc(PageRequest.of(0, 100)).stream()
                .map(adminMapper::toAuditRow)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getUsers() {
        return userRepository.findByOrderByIdDesc(PageRequest.of(0, 100)).stream()
                .map(adminMapper::toUserSummaryRow)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getLearningReport() {
        return userRepository.findLearningReport();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getLessonReport() {
        return userRepository.findLessonReport();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAnalytics() {
        return userRepository.findAnalytics();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getContactMessages() {
        return contactMessageRepository.findByOrderByCreatedAtDesc(PageRequest.of(0, 50)).stream()
                .map(adminMapper::toContactRow)
                .toList();
    }
}

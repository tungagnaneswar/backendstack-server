package com.example.backendstack.mapper;

import com.example.backendstack.dto.AdminDtos.AccessAccountResponse;
import com.example.backendstack.entity.AdminAuditLog;
import com.example.backendstack.entity.ContactMessage;
import com.example.backendstack.entity.User;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Maps JPA admin entities ({@link User}, {@link AdminAuditLog}, {@link ContactMessage}) to response DTOs.
 */
@Component
public class AdminMapper {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC);

    public AccessAccountResponse toAccessAccountResponse(User user) {
        return new AccessAccountResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getPermissions(),
                Boolean.TRUE.equals(user.getSuspended()),
                user.getAccessVersion() != null ? user.getAccessVersion() : 0
        );
    }

    public Map<String, Object> toAuditRow(AdminAuditLog entry) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("Actor", entry.getActorId());
        row.put("Action", entry.getAction());
        row.put("Type", entry.getTargetType());
        row.put("Target", entry.getTargetId());
        row.put("Time", entry.getCreatedAt());
        return row;
    }

    public Map<String, Object> toUserSummaryRow(User user) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", user.getId());
        row.put("Name", user.getName());
        row.put("Email", user.getEmail());
        row.put("Role", user.getRole());
        row.put("Joined", user.getCreatedAt() != null ? DATE_FMT.format(user.getCreatedAt()) : null);
        return row;
    }

    public Map<String, Object> toContactRow(ContactMessage msg) {
        String sender = Stream.of(msg.getFirstName(), msg.getLastName())
                .filter(s -> s != null && !s.isBlank())
                .reduce((a, b) -> a + " " + b)
                .orElse("");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("Received", msg.getCreatedAt() != null ? DATE_FMT.format(msg.getCreatedAt()) : null);
        row.put("Sender", sender);
        row.put("Email", msg.getEmail());
        row.put("Institution", msg.getInstitution());
        row.put("Message", msg.getMessage());
        return row;
    }
}

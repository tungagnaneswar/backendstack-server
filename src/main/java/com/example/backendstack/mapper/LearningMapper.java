package com.example.backendstack.mapper;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.LearningDtos.LearningStateResponse;
import com.example.backendstack.repository.SessionDb;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

/**
 * Maps learner progress and draft rows to typed learning DTOs.
 */
@Component
@RequiredArgsConstructor
public class LearningMapper {

    private final SessionDb db;

    public LearningStateResponse toLearningStateResponse(Map<String, Object> row) {
        Timestamp joinedTs = (Timestamp) row.get("joined");
        Instant joined = joinedTs != null ? joinedTs.toInstant() : null;
        return new LearningStateResponse(
                joined,
                db.toStringList(row.get("pins")),
                db.toStringList(row.get("solved")),
                db.toStringList(row.get("badges")),
                db.parseJson(row.get("darkMode")),
                db.parseJson(row.get("lessons"))
        );
    }
}

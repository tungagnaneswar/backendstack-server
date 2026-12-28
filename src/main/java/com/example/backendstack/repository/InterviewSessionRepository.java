package com.example.backendstack.repository;

import com.example.backendstack.dto.InterviewerPersonality;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * PostgreSQL RLS-scoped persistence for interview sessions and turns
 * ({@code public.interview_sessions} and {@code public.interview_turns}).
 */
@Repository
@Slf4j
@RequiredArgsConstructor
public class InterviewSessionRepository {

    private final SessionDb db;

    public boolean supportsPersonalityColumns() {
        Optional<Map<String, Object>> row = db.queryOne("""
                SELECT count(*)::int AS cnt
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name = 'interview_sessions'
                  AND column_name = 'personality_id'
                """);
        return row.map(r -> ((Number) r.get("cnt")).intValue() > 0).orElse(false);
    }

    public boolean supportsEndedAtUpdate() {
        Optional<Map<String, Object>> row = db.queryOne("""
                SELECT has_column_privilege(current_user, 'public.interview_sessions', 'ended_at', 'UPDATE') AS ok
                """);
        return row.map(r -> Boolean.TRUE.equals(r.get("ok"))).orElse(false);
    }

    /**
     * Persists a newly started interview session with locked personality metadata under RLS.
     */
    public boolean insertStartedSession(
            UUID userId,
            UUID sessionId,
            UUID questionId,
            String role,
            String mode,
            InterviewerPersonality personality,
            String resolvedVoice
    ) {
        return db.inTransaction(() -> {
            if (supportsPersonalityColumns()) {
                Map<String, Object> snapshot = new LinkedHashMap<>();
                snapshot.put("id", personality.id());
                snapshot.put("name", personality.name());
                snapshot.put("formalityLevel", personality.formalityLevel());
                snapshot.put("emotionalExpressiveness", personality.emotionalExpressiveness());
                snapshot.put("humourLevel", personality.humourLevel());
                snapshot.put("speakingSpeed", personality.speakingSpeed());
                snapshot.put("voiceId", resolvedVoice);

                int updated = db.update("""
                        INSERT INTO interview_sessions(
                          id, user_id, role, mode, personality_id, personality_name,
                          voice_id, question_id, personality_snapshot
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                        ON CONFLICT (id) DO NOTHING
                        """,
                        sessionId,
                        userId,
                        role,
                        mode,
                        personality.id(),
                        personality.name(),
                        resolvedVoice,
                        questionId,
                        db.toJson(snapshot)
                );
                return updated > 0;
            }

            log.debug("interview_sessions personality_id column missing; run migration 010 to persist personality metadata");
            int updated = db.update("""
                    INSERT INTO interview_sessions(id, user_id, role, mode)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (id) DO NOTHING
                    """, sessionId, userId, role, mode);
            return updated > 0;
        });
    }

    public Optional<String> findSessionPersonalityId(UUID sessionId) {
        if (sessionId == null) {
            return Optional.empty();
        }
        return db.scoped(() -> {
            if (!supportsPersonalityColumns()) {
                return Optional.empty();
            }
            return db.queryOne("""
                    SELECT personality_id
                    FROM interview_sessions
                    WHERE id = ?
                    """, sessionId).map(r -> (String) r.get("personality_id"));
        });
    }

    /**
     * Marks an existing owned interview session completed and saves its scored turn
     * (without changing the session's locked personality).
     */
    public boolean saveCompletedTurn(
            UUID userId,
            UUID sessionId,
            String question,
            String answer,
            Integer score,
            String feedback,
            String source
    ) {
        return db.inTransaction(() -> {
            boolean sessionExists = db.queryOne("""
                    SELECT id FROM interview_sessions WHERE id = ?
                    """, sessionId).isPresent();
            if (!sessionExists) {
                return false;
            }

            if (supportsEndedAtUpdate()) {
                db.update("""
                        UPDATE interview_sessions
                        SET ended_at = now()
                        WHERE id = ? AND ended_at IS NULL
                        """, sessionId);
            }

            int nextPosition = db.queryOne("""
                    SELECT coalesce(max(position), 0) + 1 AS next_pos
                    FROM interview_turns
                    WHERE session_id = ?
                    """, sessionId).map(r -> ((Number) r.get("next_pos")).intValue()).orElse(1);

            int rows = db.update("""
                    INSERT INTO interview_turns(session_id, position, question, answer, score, feedback, source)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, sessionId, nextPosition, question, answer, score, feedback, source);
            return rows > 0;
        });
    }

    /**
     * Saves a voice transcript answer, attaching to an existing session or inserting a new session
     * locked to the selected {@link InterviewerPersonality}.
     */
    public int saveVoiceAnswerWithPersonality(
            UUID userId,
            UUID questionId,
            UUID existingSessionId,
            String answer,
            Integer score,
            String feedback,
            String source,
            InterviewerPersonality personality,
            String resolvedVoice
    ) {
        return db.inTransaction(() -> {
            if (existingSessionId != null) {
                Optional<Map<String, Object>> promptRow = db.queryOne("""
                        SELECT question FROM interview_questions
                        WHERE id = ? AND is_published AND cardinality(voice_points) > 0
                        """, questionId);
                String questionText = promptRow.map(r -> (String) r.get("question")).orElse(null);
                if (questionText != null && saveCompletedTurn(
                        userId,
                        existingSessionId,
                        questionText,
                        answer,
                        score,
                        feedback,
                        source != null ? source : "fallback"
                )) {
                    return 1;
                }
            }

            if (supportsPersonalityColumns()) {
                Map<String, Object> snapshot = new LinkedHashMap<>();
                snapshot.put("id", personality.id());
                snapshot.put("name", personality.name());
                snapshot.put("speakingSpeed", personality.speakingSpeed());
                snapshot.put("voiceId", resolvedVoice);

                return db.update("""
                        WITH prompt AS (
                          SELECT id, category, question FROM interview_questions
                          WHERE id = ? AND is_published AND cardinality(voice_points) > 0
                        ), session AS (
                          INSERT INTO interview_sessions(
                            user_id, role, mode, ended_at, personality_id, personality_name,
                            voice_id, question_id, personality_snapshot
                          )
                          SELECT ?, category, 'voice', now(), ?, ?, ?, id, ?::jsonb
                          FROM prompt RETURNING id
                        )
                        INSERT INTO interview_turns(session_id, position, question, answer, score, feedback, source)
                        SELECT session.id, 1, prompt.question, ?, ?, ?, ?
                        FROM session, prompt
                        """,
                        questionId,
                        userId,
                        personality.id(),
                        personality.name(),
                        resolvedVoice,
                        db.toJson(snapshot),
                        answer,
                        score,
                        feedback,
                        source != null ? source : "fallback"
                );
            }

            return db.update("""
                    WITH prompt AS (
                      SELECT category, question FROM interview_questions
                      WHERE id = ? AND is_published AND cardinality(voice_points) > 0
                    ), session AS (
                      INSERT INTO interview_sessions(user_id, role, mode, ended_at)
                      SELECT ?, category, 'voice', now() FROM prompt RETURNING id
                    )
                    INSERT INTO interview_turns(session_id, position, question, answer, score, feedback, source)
                    SELECT session.id, 1, prompt.question, ?, ?, ?, ?
                    FROM session, prompt
                    """,
                    questionId,
                    userId,
                    answer,
                    score,
                    feedback,
                    source != null ? source : "fallback"
            );
        });
    }

    public List<Map<String, Object>> findRecentVoiceAnswers(UUID userId) {
        return db.scoped(() -> {
            if (supportsPersonalityColumns()) {
                return db.queryList("""
                        SELECT t.question, t.answer, t.score,
                          s.personality_id AS "personalityId",
                          s.personality_name AS "personalityName",
                          s.started_at AS "savedAt"
                        FROM interview_sessions s
                        JOIN interview_turns t ON t.session_id = s.id
                        WHERE s.user_id = ? AND s.mode = 'voice'
                        ORDER BY s.started_at DESC, t.position DESC
                        LIMIT 10
                        """, userId);
            }
            return db.queryList("""
                    SELECT t.question, t.answer, t.score,
                      'friendly_conversational' AS "personalityId",
                      'Friendly & Conversational' AS "personalityName",
                      s.started_at AS "savedAt"
                    FROM interview_sessions s
                    JOIN interview_turns t ON t.session_id = s.id
                    WHERE s.user_id = ? AND s.mode = 'voice'
                    ORDER BY s.started_at DESC, t.position DESC
                    LIMIT 10
                    """, userId);
        });
    }
}

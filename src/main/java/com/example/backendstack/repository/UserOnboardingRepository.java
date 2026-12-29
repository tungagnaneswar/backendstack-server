package com.example.backendstack.repository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * PostgreSQL RLS-scoped persistence for learner onboarding settings.
 * Writes to {@code public.user_onboarding} when migration 011 is applied,
 * and falls back safely to {@code public.user_profile.preferences.onboarding} before migration.
 */
@Repository
@Slf4j
@RequiredArgsConstructor
public class UserOnboardingRepository {

    private final SessionDb db;

    public boolean supportsOnboardingTable() {
        return db.queryOne("SELECT to_regclass('public.user_onboarding') IS NOT NULL AS exists")
                .map(r -> Boolean.TRUE.equals(r.get("exists")))
                .orElse(false);
    }

    public Optional<OnboardingRecord> findByUserId(UUID userId) {
        return db.scoped(() -> {
            if (supportsOnboardingTable()) {
                Optional<Map<String, Object>> row = db.queryOne("""
                        SELECT experience_stage, primary_track, preferred_personality_id,
                               daily_goal_minutes, completed_at
                        FROM public.user_onboarding
                        WHERE user_id = ?
                        """, userId);
                if (row.isPresent()) {
                    Map<String, Object> r = row.get();
                    return Optional.of(new OnboardingRecord(
                            (String) r.get("experience_stage"),
                            (String) r.get("primary_track"),
                            (String) r.get("preferred_personality_id"),
                            ((Number) r.get("daily_goal_minutes")).intValue(),
                            toInstant(r.get("completed_at"))
                    ));
                }
            }

            Optional<Map<String, Object>> prefRow = db.queryOne("""
                    SELECT preferences->'onboarding' AS onboarding
                    FROM public.user_profile
                    WHERE user_id = ? AND preferences->'onboarding' IS NOT NULL
                    """, userId);
            if (prefRow.isPresent() && prefRow.get().get("onboarding") != null) {
                Object parsed = db.parseJson(prefRow.get().get("onboarding"));
                if (parsed instanceof Map<?, ?> map) {
                    Object stage = map.get("experienceStage");
                    Object track = map.get("primaryTrack");
                    Object personality = map.get("preferredPersonalityId");
                    Object mins = map.get("dailyGoalMinutes");
                    Object completed = map.get("completedAt");
                    if (stage instanceof String s && track instanceof String t && mins instanceof Number n) {
                        Instant at = completed instanceof String cs ? parseInstantOrNow(cs) : Instant.now();
                        return Optional.of(new OnboardingRecord(
                                s,
                                t,
                                personality instanceof String p ? p : "friendly_conversational",
                                n.intValue(),
                                at
                        ));
                    }
                }
            }
            return Optional.empty();
        });
    }

    public OnboardingRecord save(
            UUID userId,
            String experienceStage,
            String primaryTrack,
            String preferredPersonalityId,
            int dailyGoalMinutes
    ) {
        return db.inTransaction(() -> {
            if (supportsOnboardingTable()) {
                Map<String, Object> saved = db.queryOne("""
                        INSERT INTO public.user_onboarding (
                          user_id, experience_stage, primary_track,
                          preferred_personality_id, daily_goal_minutes
                        )
                        VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT (user_id) DO UPDATE SET
                          experience_stage = EXCLUDED.experience_stage,
                          primary_track = EXCLUDED.primary_track,
                          preferred_personality_id = EXCLUDED.preferred_personality_id,
                          daily_goal_minutes = EXCLUDED.daily_goal_minutes,
                          updated_at = now()
                        RETURNING completed_at
                        """, userId, experienceStage, primaryTrack, preferredPersonalityId, dailyGoalMinutes)
                        .orElseThrow(() -> new IllegalStateException("Onboarding save returned no row"));

                return new OnboardingRecord(
                        experienceStage,
                        primaryTrack,
                        preferredPersonalityId,
                        dailyGoalMinutes,
                        toInstant(saved.get("completed_at"))
                );
            }

            log.debug("user_onboarding table not yet created; storing onboarding data under user_profile.preferences");
            Instant now = Instant.now();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("experienceStage", experienceStage);
            payload.put("primaryTrack", primaryTrack);
            payload.put("preferredPersonalityId", preferredPersonalityId);
            payload.put("dailyGoalMinutes", dailyGoalMinutes);
            payload.put("completedAt", now.toString());

            db.update("INSERT INTO public.user_profile(user_id) VALUES (?) ON CONFLICT DO NOTHING", userId);
            int updated = db.update("""
                    UPDATE public.user_profile
                    SET preferences = coalesce(preferences, '{}'::jsonb) || jsonb_build_object('onboarding', ?::jsonb),
                        updated_at = now()
                    WHERE user_id = ?
                    """, db.toJson(payload), userId);
            if (updated != 1) throw new IllegalStateException("Onboarding preferences were not saved");

            return new OnboardingRecord(experienceStage, primaryTrack, preferredPersonalityId, dailyGoalMinutes, now);
        });
    }

    private static Instant toInstant(Object val) {
        if (val instanceof Instant i) return i;
        if (val instanceof Timestamp ts) return ts.toInstant();
        if (val instanceof String s) return parseInstantOrNow(s);
        return Instant.now();
    }

    private static Instant parseInstantOrNow(String raw) {
        try {
            return Instant.parse(raw);
        } catch (Exception ignored) {
            return Instant.now();
        }
    }

    public record OnboardingRecord(
            String experienceStage,
            String primaryTrack,
            String preferredPersonalityId,
            int dailyGoalMinutes,
            Instant completedAt
    ) {
    }
}

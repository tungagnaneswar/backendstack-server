package com.example.backendstack.repository;

import com.example.backendstack.dto.VoiceInterviewDtos.VoiceEvaluateResponse;
import com.example.backendstack.dto.VoiceInterviewDtos.VoiceTurnDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class AdaptiveInterviewRepository {
    private final SessionDb db;

    public record Source(String title, String url, String body) {}
    public record Plan(String topic, String scenario, String foundation, String challenge,
                       String hint, String acceptable, String misconception, String level,
                       String revisit, List<Source> sources) {
        public String context() {
            return "\nPrivate interviewer notes. Do not read aloud. Level: " + level
                    + ". Probe a prior gap only if relevant: " + revisit
                    + gradingNotes();
        }
        public String gradingNotes() {
            return "\nCredit equivalent solutions: " + acceptable
                    + ". Check for this misconception without assuming it: " + misconception
                    + ". References: " + sources.stream().map(Source::body).toList();
        }
    }
    public record Recommendation(UUID questionId, String reason) {}

    public boolean ready() {
        return db.queryOne("SELECT to_regclass('public.question_rubrics') IS NOT NULL AS ready")
                .map(r -> Boolean.TRUE.equals(r.get("ready"))).orElse(false);
    }

    public Optional<Recommendation> recommend(UUID user) {
        if (!ready()) return Optional.empty();
        return db.queryOne("""
                SELECT q.id, CASE WHEN m.mean_score < 65 THEN 'Revisit a skill from your last rounds'
                     WHEN r.track=o.primary_track THEN 'From your chosen learning track'
                     ELSE 'Try a different production problem' END AS reason
                FROM question_rubrics r JOIN interview_questions q ON q.id=r.question_id
                LEFT JOIN user_onboarding o ON o.user_id=?
                LEFT JOIN user_skill_mastery m ON m.user_id=? AND m.topic=r.topic
                LEFT JOIN (SELECT topic,max(created_at) AS last_seen FROM interview_evaluations
                           WHERE user_id=? GROUP BY topic) h ON h.topic=r.topic
                WHERE q.is_published AND cardinality(q.voice_points)>0
                ORDER BY (h.last_seen IS NOT NULL AND h.last_seen > now()-interval '15 minutes'),
                  coalesce(m.mean_score<65,false) DESC, (r.track=o.primary_track) DESC NULLS LAST,
                  h.last_seen NULLS FIRST, q.position,q.id LIMIT 1
                """, (rs,n) -> new Recommendation(rs.getObject("id",UUID.class), rs.getString("reason")),
                user,user,user);
    }

    public Optional<Plan> plan(UUID question, UUID user, String query) {
        if (question == null || !ready()) return Optional.empty();
        var row = db.queryOne("""
                SELECT r.*, CASE WHEN m.mean_score>=80 THEN 'Stretch'
                   WHEN m.mean_score<55 OR (m.mean_score IS NULL AND o.experience_stage='student')
                     THEN 'Foundation' ELSE 'Core' END AS level,
                   coalesce((SELECT min(w.point) FROM user_weaknesses w WHERE w.topic=r.topic
                     AND w.user_id=?),'') AS revisit
                FROM question_rubrics r LEFT JOIN user_skill_mastery m ON m.topic=r.topic AND m.user_id=?
                LEFT JOIN user_onboarding o ON o.user_id=? WHERE question_id=?
                """,user,user,user,question);
        return row.map(r -> {
            String topic = (String) r.get("topic");
            var sources = db.query("""
                    SELECT d.title,d.url,c.body FROM knowledge_chunks c
                    JOIN knowledge_documents d ON d.slug=c.document
                    JOIN question_rubrics r ON r.question_id=?
                    WHERE c.topic=? AND d.published AND c.reviewed_at IS NOT NULL
                    ORDER BY %s ts_rank(to_tsvector('english',c.body),plainto_tsquery('english',?)) DESC,
                             c.slug LIMIT 3
                    """.formatted(vectorOrder()), (rs,n) -> new Source(rs.getString(1),rs.getString(2),rs.getString(3)),
                    question,topic,query);
            return new Plan(topic,(String) r.get("scenario"),(String) r.get("foundation"),
                    (String) r.get("challenge"),(String) r.get("hint"),(String) r.get("acceptable"),
                    (String) r.get("misconception"),(String) r.get("level"),(String) r.get("revisit"),sources);
        });
    }

    private String vectorOrder() {
        return db.queryOne("SELECT to_regclass('public.voice_similarity') IS NOT NULL AS enabled")
                .filter(r -> Boolean.TRUE.equals(r.get("enabled")))
                .map(r -> "(SELECT distance FROM voice_similarity v WHERE v.question_id=r.question_id AND v.slug=c.slug) NULLS LAST,")
                .orElse("");
    }

    public boolean complete(UUID session, UUID user, Plan plan, String question, String transcript,
                            List<VoiceTurnDto> conversation, VoiceEvaluateResponse score) {
        return db.inTransaction(() -> {
            int inserted = db.update("""
                    INSERT INTO interview_evaluations(session_id,user_id,topic,level,score,engine,report)
                    VALUES(?,?,?,?,?,?,?::jsonb) ON CONFLICT DO NOTHING
                    """,session,user,plan.topic(),plan.level(),score.overallScore(),score.engine(),db.toJson(score));
            if (inserted == 0) return false;
            db.update("UPDATE interview_sessions SET ended_at=now() WHERE id=? AND user_id=? AND ended_at IS NULL",session,user);
            int position = ((Number) db.queryOne("SELECT coalesce(max(position),0) AS pos FROM interview_turns WHERE session_id=?",session)
                    .orElseThrow().get("pos")).intValue();
            String prompt = question;
            var turns = conversation.stream().anyMatch(t -> t.role().equals("candidate"))
                    ? conversation : List.of(new VoiceTurnDto("candidate",transcript));
            int remaining = (int) turns.stream().filter(t -> t.role().equals("candidate")).count();
            for (VoiceTurnDto turn : turns) {
                if (turn.role().equals("interviewer")) {
                    prompt = turn.text();
                    continue;
                }
                boolean last = --remaining == 0;
                db.update("""
                        INSERT INTO interview_turns(session_id,position,question,answer,score,feedback,source)
                        VALUES(?,?,?,?,?,?,?)
                        """,session,++position,prompt,turn.text(),last ? score.overallScore() : null,
                        last ? score.detailedSummary() : null,score.engine().equals("rubric-nlp") ? "fallback" : "ai");
            }
            return true;
        });
    }

    public boolean rate(UUID session, UUID user, String rating) {
        return db.update("""
                INSERT INTO interview_feedback(session_id,user_id,rating)
                SELECT session_id,user_id,? FROM interview_evaluations WHERE session_id=? AND user_id=?
                ON CONFLICT DO NOTHING
                """,rating,session,user)>0;
    }
}

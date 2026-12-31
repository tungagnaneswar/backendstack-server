-- Disposable empty PostgreSQL database only
CREATE ROLE backendstack_app;
CREATE SCHEMA bs;
CREATE FUNCTION bs.actor() RETURNS uuid LANGUAGE sql AS $$SELECT current_setting('test.actor')::uuid$$;
GRANT USAGE ON SCHEMA bs TO backendstack_app;
CREATE TABLE users(id uuid PRIMARY KEY);
CREATE TABLE _migrations(filename text PRIMARY KEY);
CREATE TABLE interview_questions(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),category text,question text,answer text,position int,is_published boolean);
CREATE TABLE interview_sessions(id uuid PRIMARY KEY,user_id uuid,mode text,question_id uuid);
CREATE TABLE user_onboarding(user_id uuid,experience_stage text,primary_track text);
GRANT SELECT ON user_onboarding,interview_questions TO backendstack_app;
CREATE TABLE interview_turns(score int CHECK(score BETWEEN 1 AND 10),source text CHECK(source IN ('ai','fallback')));
GRANT SELECT ON interview_sessions TO backendstack_app;
\ir ../design/04-voice-prompts.sql
\ir ../migrations/015_adaptive_voice.sql
\ir ../migrations/015_adaptive_voice.sql
INSERT INTO users VALUES(gen_random_uuid()) RETURNING id AS actor \gset
INSERT INTO interview_sessions SELECT gen_random_uuid(),:'actor','voice',id FROM interview_questions LIMIT 1 RETURNING id AS sid \gset
SET ROLE backendstack_app;
SET test.actor=:'actor';
INSERT INTO interview_evaluations(session_id,user_id,topic,level,score,engine,report)
 VALUES(:'sid',bs.actor(),'locking','Core',82,'openai','{"missedKeyPoints":["retry"]}');
INSERT INTO interview_feedback(session_id,user_id,rating) VALUES(:'sid',bs.actor(),'helpful');
DO $$ BEGIN
 ASSERT (SELECT count(*) FROM question_rubrics)=6;
 ASSERT (SELECT mean_score FROM user_skill_mastery)=82;
 ASSERT (SELECT point FROM user_weaknesses)='retry';
 PERFORM set_config('test.actor',gen_random_uuid()::text,true);
 ASSERT NOT EXISTS(SELECT FROM user_skill_mastery);
 ASSERT NOT EXISTS(SELECT FROM user_weaknesses);
 ASSERT NOT EXISTS(SELECT FROM interview_feedback);
END $$;

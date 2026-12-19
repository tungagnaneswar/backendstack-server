-- Run once on the original Prisma schema. See README.md before applying.
BEGIN;
SET LOCAL search_path = public, pg_catalog;
SET LOCAL lock_timeout = '5s';

-- Legacy 001 creates UUID user IDs. The Prisma API and billing tables require integers.
DO $guard$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'users'
      AND column_name = 'id' AND data_type = 'integer'
  ) THEN
    RAISE EXCEPTION 'Expected public.users.id to be integer. Reconcile the legacy user schema first.';
  END IF;
  IF to_regclass('user_profile') IS NULL OR to_regclass('user_tokens') IS NULL
     OR to_regclass('courses') IS NULL OR to_regclass('payments') IS NULL
     OR to_regclass('subscription_plans') IS NULL OR to_regclass('user_subscriptions') IS NULL THEN
    RAISE EXCEPTION 'Missing baseline tables. Check the original Prisma schema before proceeding.';
  END IF;
END
$guard$;

-- CreateTable
CREATE TABLE "course_catalog" (
    "course_id" UUID NOT NULL,
    "slug" TEXT NOT NULL,
    "position" INTEGER NOT NULL,
    "level_label" TEXT,
    "icon" TEXT,
    "tags" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "course_catalog_pkey" PRIMARY KEY ("course_id")
);

-- CreateTable
CREATE TABLE "lessons" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "course_id" UUID NOT NULL,
    "slug" TEXT NOT NULL,
    "position" INTEGER NOT NULL,
    "title" TEXT NOT NULL,
    "description" TEXT NOT NULL,
    "category" TEXT NOT NULL,
    "author" TEXT NOT NULL,
    "read_time" TEXT NOT NULL,
    "keywords" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "published_at" TIMESTAMPTZ(6),
    "is_published" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "lessons_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "lesson_sections" (
    "lesson_id" UUID NOT NULL,
    "anchor" TEXT NOT NULL,
    "position" INTEGER NOT NULL,
    "title" TEXT NOT NULL,
    "content" TEXT NOT NULL,

    CONSTRAINT "lesson_sections_pkey" PRIMARY KEY ("lesson_id","anchor")
);

-- CreateTable
CREATE TABLE "lesson_completions" (
    "user_id" INTEGER NOT NULL,
    "lesson_id" UUID NOT NULL,
    "completed_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "xp" INTEGER NOT NULL DEFAULT 50,

    CONSTRAINT "lesson_completions_pkey" PRIMARY KEY ("user_id","lesson_id")
);

-- CreateTable
CREATE TABLE "badges" (
    "code" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "description" TEXT NOT NULL,

    CONSTRAINT "badges_pkey" PRIMARY KEY ("code")
);

-- CreateTable
CREATE TABLE "user_badges" (
    "user_id" INTEGER NOT NULL,
    "badge_code" TEXT NOT NULL,
    "awarded_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "user_badges_pkey" PRIMARY KEY ("user_id","badge_code")
);

-- CreateTable
CREATE TABLE "practice_tracks" (
    "slug" TEXT NOT NULL,
    "label" TEXT NOT NULL,
    "position" INTEGER NOT NULL,

    CONSTRAINT "practice_tracks_pkey" PRIMARY KEY ("slug")
);

-- CreateTable
CREATE TABLE "practice_problems" (
    "id" TEXT NOT NULL,
    "track_slug" TEXT NOT NULL,
    "position" INTEGER NOT NULL,
    "company" TEXT NOT NULL,
    "company_url" TEXT NOT NULL,
    "resource_url" TEXT NOT NULL,
    "topics" TEXT[] NOT NULL,
    "is_published" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "practice_problems_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "problem_versions" (
    "problem_id" TEXT NOT NULL,
    "revision" INTEGER NOT NULL,
    "title" TEXT NOT NULL,
    "difficulty" TEXT NOT NULL,
    "kind" TEXT NOT NULL,
    "task" TEXT NOT NULL,
    "description" TEXT NOT NULL,
    "examples" JSONB NOT NULL,
    "constraints" TEXT[] NOT NULL,
    "hints" TEXT[] NOT NULL,
    "starter" TEXT NOT NULL,
    "solution" TEXT NOT NULL,
    "reference_code" TEXT,
    "review_criteria" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "published_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "problem_versions_pkey" PRIMARY KEY ("problem_id","revision")
);

-- CreateTable
CREATE TABLE "practice_cases" (
    "problem_id" TEXT NOT NULL,
    "revision" INTEGER NOT NULL,
    "position" INTEGER NOT NULL,
    "name" TEXT NOT NULL,
    "input" TEXT NOT NULL,
    "expected" JSONB NOT NULL,

    CONSTRAINT "practice_cases_pkey" PRIMARY KEY ("problem_id","revision","position")
);

-- CreateTable
CREATE TABLE "practice_drafts" (
    "user_id" INTEGER NOT NULL,
    "problem_id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "lock_version" INTEGER NOT NULL DEFAULT 1,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "practice_drafts_pkey" PRIMARY KEY ("user_id","problem_id")
);

-- CreateTable
CREATE TABLE "practice_solves" (
    "user_id" INTEGER NOT NULL,
    "problem_id" TEXT NOT NULL,
    "source" TEXT NOT NULL,
    "solved_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "practice_solves_pkey" PRIMARY KEY ("user_id","problem_id")
);

-- CreateTable
CREATE TABLE "practice_attempts" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "user_id" INTEGER NOT NULL,
    "request_id" UUID NOT NULL,
    "problem_id" TEXT NOT NULL,
    "revision" INTEGER NOT NULL,
    "mode" TEXT NOT NULL,
    "outcome" TEXT NOT NULL,
    "duration_ms" INTEGER,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "practice_attempts_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "practice_case_results" (
    "attempt_id" UUID NOT NULL,
    "problem_id" TEXT NOT NULL,
    "revision" INTEGER NOT NULL,
    "position" INTEGER NOT NULL,
    "status" TEXT NOT NULL,

    CONSTRAINT "practice_case_results_pkey" PRIMARY KEY ("attempt_id","position")
);

-- CreateTable
CREATE TABLE "interview_questions" (
    "position" INTEGER NOT NULL DEFAULT 1 CHECK (position > 0),
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "category" TEXT NOT NULL,
    "question" TEXT NOT NULL,
    "answer" TEXT NOT NULL,
    "example" TEXT,
    "is_published" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "interview_questions_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "interview_sessions" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "user_id" INTEGER NOT NULL,
    "role" TEXT NOT NULL,
    "industry" TEXT,
    "difficulty" TEXT,
    "mode" TEXT NOT NULL,
    "started_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "ended_at" TIMESTAMPTZ(6),

    CONSTRAINT "interview_sessions_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "interview_turns" (
    "session_id" UUID NOT NULL,
    "position" INTEGER NOT NULL,
    "question" TEXT NOT NULL,
    "answer" TEXT,
    "score" INTEGER,
    "feedback" TEXT,
    "source" TEXT NOT NULL,

    CONSTRAINT "interview_turns_pkey" PRIMARY KEY ("session_id","position")
);

-- CreateTable
CREATE TABLE "quizzes" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "course_id" UUID,
    "title" TEXT NOT NULL,
    "is_published" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "quizzes_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "quiz_questions" (
    "quiz_id" UUID NOT NULL,
    "position" INTEGER NOT NULL,
    "prompt" TEXT NOT NULL,
    "options" TEXT[] NOT NULL,
    "correct_index" INTEGER NOT NULL,
    "explanation" TEXT,

    CONSTRAINT "quiz_questions_pkey" PRIMARY KEY ("quiz_id","position")
);

-- CreateTable
CREATE TABLE "quiz_attempts" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "user_id" INTEGER NOT NULL,
    "quiz_id" UUID NOT NULL,
    "started_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "submitted_at" TIMESTAMPTZ(6),

    CONSTRAINT "quiz_attempts_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "quiz_answers" (
    "attempt_id" UUID NOT NULL,
    "quiz_id" UUID NOT NULL,
    "position" INTEGER NOT NULL,
    "selected_index" INTEGER NOT NULL,

    CONSTRAINT "quiz_answers_pkey" PRIMARY KEY ("attempt_id","position")
);

-- CreateTable
CREATE TABLE "articles" (
    "position" INTEGER NOT NULL DEFAULT 1 CHECK (position > 0),
    "slug" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "excerpt" TEXT NOT NULL,
    "author" JSONB NOT NULL,
    "read_time" TEXT NOT NULL,
    "cover_image" TEXT,
    "cover_theme" TEXT NOT NULL,
    "tags" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "sections" JSONB NOT NULL,
    "metadata" JSONB NOT NULL DEFAULT '{}',
    "published_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "articles_pkey" PRIMARY KEY ("slug")
);

-- CreateTable
CREATE TABLE "jobs" (
    "id" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "company" TEXT NOT NULL,
    "company_logo" TEXT,
    "company_color" TEXT,
    "location" TEXT NOT NULL,
    "type" TEXT NOT NULL,
    "experience" TEXT NOT NULL,
    "salary" TEXT,
    "batch" TEXT,
    "source" TEXT NOT NULL,
    "source_url" TEXT NOT NULL,
    "posted_at" TIMESTAMPTZ(6),
    "deadline" TIMESTAMPTZ(6),
    "tags" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "description" TEXT NOT NULL,
    "requirements" TEXT[] NOT NULL,
    "verified" BOOLEAN NOT NULL DEFAULT false,
    "featured" BOOLEAN NOT NULL DEFAULT false,
    "is_published" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "jobs_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "saved_jobs" (
    "user_id" INTEGER NOT NULL,
    "job_id" TEXT NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "saved_jobs_pkey" PRIMARY KEY ("user_id","job_id")
);

-- CreateTable
CREATE TABLE "resources" (
    "position" INTEGER NOT NULL DEFAULT 1 CHECK (position > 0),
    "id" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "url" TEXT NOT NULL,
    "category" TEXT NOT NULL,
    "description" TEXT NOT NULL,
    "tags" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "pricing" TEXT NOT NULL,
    "is_published" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "resources_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "pinned_resources" (
    "user_id" INTEGER NOT NULL,
    "resource_id" TEXT NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "pinned_resources_pkey" PRIMARY KEY ("user_id","resource_id")
);

-- CreateTable
CREATE TABLE IF NOT EXISTS "support_feedback" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "email" VARCHAR(255),
    "feedback" TEXT NOT NULL,
    "category" VARCHAR(50) DEFAULT 'general',
    "status" VARCHAR(50) DEFAULT 'new',
    "created_at" TIMESTAMPTZ(6) DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "support_feedback_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE IF NOT EXISTS "support_gift_cards" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "code" VARCHAR(100) NOT NULL,
    "amount" DECIMAL(10,2),
    "donor_email" VARCHAR(255),
    "donor_name" VARCHAR(255),
    "note" TEXT,
    "status" VARCHAR(50) DEFAULT 'pending',
    "ip_address" VARCHAR(100),
    "user_agent" TEXT,
    "redeemed_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "support_gift_cards_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "contact_messages" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "first_name" TEXT NOT NULL,
    "last_name" TEXT,
    "email" VARCHAR(255) NOT NULL,
    "institution" TEXT,
    "message" TEXT NOT NULL,
    "status" TEXT NOT NULL DEFAULT 'new',
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "contact_messages_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "uploaded_files" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "owner_id" INTEGER,
    "course_id" UUID,
    "bucket" TEXT NOT NULL,
    "object_key" TEXT NOT NULL,
    "content_type" TEXT NOT NULL,
    "size_bytes" BIGINT NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "uploaded_files_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "admin_audit_log" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "actor_id" INTEGER,
    "action" TEXT NOT NULL,
    "target_type" TEXT NOT NULL,
    "target_id" TEXT NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "admin_audit_log_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "payment_events" (
    "event_id" TEXT NOT NULL,
    "payment_id" UUID,
    "event_type" TEXT NOT NULL,
    "received_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "processed_at" TIMESTAMPTZ(6),

    CONSTRAINT "payment_events_pkey" PRIMARY KEY ("event_id")
);

-- CreateIndex
CREATE UNIQUE INDEX "course_catalog_slug_key" ON "course_catalog"("slug");

-- CreateIndex
CREATE UNIQUE INDEX "lessons_course_id_slug_key" ON "lessons"("course_id", "slug");

-- CreateIndex
CREATE UNIQUE INDEX "lessons_course_id_position_key" ON "lessons"("course_id", "position");

-- CreateIndex
CREATE UNIQUE INDEX "lesson_sections_lesson_id_position_key" ON "lesson_sections"("lesson_id", "position");

-- CreateIndex
CREATE INDEX "lesson_completions_user_id_completed_at_idx" ON "lesson_completions"("user_id", "completed_at" DESC);

-- CreateIndex
CREATE INDEX "lesson_completions_lesson_id_idx" ON "lesson_completions"("lesson_id");

-- CreateIndex
CREATE INDEX "user_badges_badge_code_idx" ON "user_badges"("badge_code");

-- CreateIndex
CREATE UNIQUE INDEX "practice_tracks_label_key" ON "practice_tracks"("label");

-- CreateIndex
CREATE UNIQUE INDEX "practice_tracks_position_key" ON "practice_tracks"("position");

-- CreateIndex
CREATE INDEX "practice_problems_company_idx" ON "practice_problems"("company");

-- CreateIndex
CREATE INDEX "practice_problems_topics_idx" ON "practice_problems" USING GIN ("topics");

-- CreateIndex
CREATE UNIQUE INDEX "practice_problems_track_slug_position_key" ON "practice_problems"("track_slug", "position");

-- CreateIndex
CREATE INDEX "problem_versions_problem_id_published_at_idx" ON "problem_versions"("problem_id", "published_at" DESC);

-- CreateIndex
CREATE INDEX "practice_drafts_problem_id_idx" ON "practice_drafts"("problem_id");

-- CreateIndex
CREATE INDEX "practice_solves_problem_id_idx" ON "practice_solves"("problem_id");

-- CreateIndex
CREATE INDEX "practice_attempts_problem_id_revision_idx" ON "practice_attempts"("problem_id", "revision");

-- CreateIndex
CREATE INDEX "practice_attempts_user_id_problem_id_created_at_idx" ON "practice_attempts"("user_id", "problem_id", "created_at" DESC);

-- CreateIndex
CREATE UNIQUE INDEX "practice_attempts_user_id_request_id_key" ON "practice_attempts"("user_id", "request_id");

-- CreateIndex
CREATE UNIQUE INDEX "practice_attempts_id_problem_id_revision_key" ON "practice_attempts"("id", "problem_id", "revision");

-- CreateIndex
CREATE INDEX "practice_case_results_problem_id_revision_position_idx" ON "practice_case_results"("problem_id", "revision", "position");

-- CreateIndex
CREATE INDEX "interview_questions_category_is_published_idx" ON "interview_questions"("category", "is_published");

-- CreateIndex
CREATE INDEX "interview_sessions_user_id_started_at_idx" ON "interview_sessions"("user_id", "started_at" DESC);

-- CreateIndex
CREATE INDEX "quizzes_course_id_is_published_idx" ON "quizzes"("course_id", "is_published");

-- CreateIndex
CREATE INDEX "quiz_attempts_user_id_started_at_idx" ON "quiz_attempts"("user_id", "started_at" DESC);

-- CreateIndex
CREATE INDEX "quiz_attempts_quiz_id_idx" ON "quiz_attempts"("quiz_id");

-- CreateIndex
CREATE UNIQUE INDEX "quiz_attempts_id_quiz_id_key" ON "quiz_attempts"("id", "quiz_id");

-- CreateIndex
CREATE INDEX "quiz_answers_quiz_id_position_idx" ON "quiz_answers"("quiz_id", "position");

-- CreateIndex
CREATE INDEX "articles_published_at_idx" ON "articles"("published_at" DESC);

-- CreateIndex
CREATE INDEX "articles_tags_idx" ON "articles" USING GIN ("tags");

-- CreateIndex
CREATE INDEX "jobs_is_published_featured_posted_at_idx" ON "jobs"("is_published", "featured", "posted_at" DESC);

-- CreateIndex
CREATE INDEX "jobs_tags_idx" ON "jobs" USING GIN ("tags");

-- CreateIndex
CREATE INDEX "saved_jobs_job_id_idx" ON "saved_jobs"("job_id");

-- CreateIndex
CREATE INDEX "resources_category_is_published_idx" ON "resources"("category", "is_published");

-- CreateIndex
CREATE INDEX "resources_tags_idx" ON "resources" USING GIN ("tags");

-- CreateIndex
CREATE INDEX "pinned_resources_resource_id_idx" ON "pinned_resources"("resource_id");

-- CreateIndex
CREATE INDEX IF NOT EXISTS "idx_support_feedback_created" ON "support_feedback"("created_at" DESC);

-- CreateIndex
CREATE INDEX IF NOT EXISTS "idx_support_gift_cards_status" ON "support_gift_cards"("status");

-- CreateIndex
CREATE INDEX IF NOT EXISTS "idx_support_gift_cards_created" ON "support_gift_cards"("created_at" DESC);

-- CreateIndex
CREATE INDEX "contact_messages_status_created_at_idx" ON "contact_messages"("status", "created_at" DESC);

-- CreateIndex
CREATE INDEX "uploaded_files_owner_id_idx" ON "uploaded_files"("owner_id");

-- CreateIndex
CREATE INDEX "uploaded_files_course_id_idx" ON "uploaded_files"("course_id");

-- CreateIndex
CREATE UNIQUE INDEX "uploaded_files_bucket_object_key_key" ON "uploaded_files"("bucket", "object_key");

-- CreateIndex
CREATE INDEX "admin_audit_log_actor_id_created_at_idx" ON "admin_audit_log"("actor_id", "created_at" DESC);

-- CreateIndex
CREATE INDEX "admin_audit_log_target_type_target_id_created_at_idx" ON "admin_audit_log"("target_type", "target_id", "created_at" DESC);

-- CreateIndex
CREATE INDEX "payment_events_payment_id_received_at_idx" ON "payment_events"("payment_id", "received_at");

-- AddForeignKey
ALTER TABLE "course_catalog" ADD CONSTRAINT "course_catalog_course_id_fkey" FOREIGN KEY ("course_id") REFERENCES "courses"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "lessons" ADD CONSTRAINT "lessons_course_id_fkey" FOREIGN KEY ("course_id") REFERENCES "courses"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "lesson_sections" ADD CONSTRAINT "lesson_sections_lesson_id_fkey" FOREIGN KEY ("lesson_id") REFERENCES "lessons"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "lesson_completions" ADD CONSTRAINT "lesson_completions_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "lesson_completions" ADD CONSTRAINT "lesson_completions_lesson_id_fkey" FOREIGN KEY ("lesson_id") REFERENCES "lessons"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "user_badges" ADD CONSTRAINT "user_badges_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "user_badges" ADD CONSTRAINT "user_badges_badge_code_fkey" FOREIGN KEY ("badge_code") REFERENCES "badges"("code") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_problems" ADD CONSTRAINT "practice_problems_track_slug_fkey" FOREIGN KEY ("track_slug") REFERENCES "practice_tracks"("slug") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "problem_versions" ADD CONSTRAINT "problem_versions_problem_id_fkey" FOREIGN KEY ("problem_id") REFERENCES "practice_problems"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_cases" ADD CONSTRAINT "practice_cases_problem_id_revision_fkey" FOREIGN KEY ("problem_id", "revision") REFERENCES "problem_versions"("problem_id", "revision") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_drafts" ADD CONSTRAINT "practice_drafts_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_drafts" ADD CONSTRAINT "practice_drafts_problem_id_fkey" FOREIGN KEY ("problem_id") REFERENCES "practice_problems"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_solves" ADD CONSTRAINT "practice_solves_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_solves" ADD CONSTRAINT "practice_solves_problem_id_fkey" FOREIGN KEY ("problem_id") REFERENCES "practice_problems"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_attempts" ADD CONSTRAINT "practice_attempts_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_attempts" ADD CONSTRAINT "practice_attempts_problem_id_revision_fkey" FOREIGN KEY ("problem_id", "revision") REFERENCES "problem_versions"("problem_id", "revision") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_case_results" ADD CONSTRAINT "practice_case_results_attempt_id_problem_id_revision_fkey" FOREIGN KEY ("attempt_id", "problem_id", "revision") REFERENCES "practice_attempts"("id", "problem_id", "revision") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "practice_case_results" ADD CONSTRAINT "practice_case_results_problem_id_revision_position_fkey" FOREIGN KEY ("problem_id", "revision", "position") REFERENCES "practice_cases"("problem_id", "revision", "position") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "interview_sessions" ADD CONSTRAINT "interview_sessions_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "interview_turns" ADD CONSTRAINT "interview_turns_session_id_fkey" FOREIGN KEY ("session_id") REFERENCES "interview_sessions"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "quizzes" ADD CONSTRAINT "quizzes_course_id_fkey" FOREIGN KEY ("course_id") REFERENCES "courses"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "quiz_questions" ADD CONSTRAINT "quiz_questions_quiz_id_fkey" FOREIGN KEY ("quiz_id") REFERENCES "quizzes"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "quiz_attempts" ADD CONSTRAINT "quiz_attempts_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "quiz_attempts" ADD CONSTRAINT "quiz_attempts_quiz_id_fkey" FOREIGN KEY ("quiz_id") REFERENCES "quizzes"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "quiz_answers" ADD CONSTRAINT "quiz_answers_attempt_id_quiz_id_fkey" FOREIGN KEY ("attempt_id", "quiz_id") REFERENCES "quiz_attempts"("id", "quiz_id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "quiz_answers" ADD CONSTRAINT "quiz_answers_quiz_id_position_fkey" FOREIGN KEY ("quiz_id", "position") REFERENCES "quiz_questions"("quiz_id", "position") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "saved_jobs" ADD CONSTRAINT "saved_jobs_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "saved_jobs" ADD CONSTRAINT "saved_jobs_job_id_fkey" FOREIGN KEY ("job_id") REFERENCES "jobs"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "pinned_resources" ADD CONSTRAINT "pinned_resources_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "pinned_resources" ADD CONSTRAINT "pinned_resources_resource_id_fkey" FOREIGN KEY ("resource_id") REFERENCES "resources"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "uploaded_files" ADD CONSTRAINT "uploaded_files_owner_id_fkey" FOREIGN KEY ("owner_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "uploaded_files" ADD CONSTRAINT "uploaded_files_course_id_fkey" FOREIGN KEY ("course_id") REFERENCES "courses"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "admin_audit_log" ADD CONSTRAINT "admin_audit_log_actor_id_fkey" FOREIGN KEY ("actor_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "payment_events" ADD CONSTRAINT "payment_events_payment_id_fkey" FOREIGN KEY ("payment_id") REFERENCES "payments"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- Domain rules outside Prisma's schema language. Positions start at one.
ALTER TABLE course_catalog ADD CHECK (position > 0);
ALTER TABLE lessons ADD CHECK (position > 0);
ALTER TABLE lesson_sections ADD CHECK (position > 0);
ALTER TABLE lesson_completions ADD CHECK (xp >= 0);
ALTER TABLE practice_tracks ADD CHECK (position > 0);
ALTER TABLE practice_problems ADD CHECK (position > 0 AND cardinality(topics) > 0);

ALTER TABLE problem_versions
  ADD CHECK (revision > 0),
  ADD CHECK (difficulty IN ('Easy', 'Medium', 'Hard')),
  ADD CHECK (kind IN ('java', 'sql', 'review')),
  ADD CONSTRAINT problem_examples CHECK (
    jsonb_typeof(examples) = 'array' AND jsonb_array_length(examples) = 2
    AND (examples -> 0) ?& ARRAY['input', 'output', 'explanation']
    AND (examples -> 1) ?& ARRAY['input', 'output', 'explanation']
  ),
  ADD CHECK (cardinality("constraints") > 0),
  ADD CHECK (cardinality(hints) = 2 AND array_position(hints, NULL) IS NULL),
  ADD CHECK ((kind = 'review') = (cardinality(review_criteria) > 0));

ALTER TABLE practice_cases ADD CHECK (position > 0);
ALTER TABLE practice_drafts ADD CHECK (lock_version > 0);
ALTER TABLE practice_solves ADD CHECK (source IN ('manual', 'browser'));
ALTER TABLE practice_attempts
  ADD CHECK (mode IN ('run', 'submit')),
  ADD CHECK (outcome IN ('passed', 'failed', 'error', 'timeout', 'stopped')),
  ADD CHECK (duration_ms >= 0);
ALTER TABLE practice_case_results ADD CHECK (status IN ('passed', 'failed', 'error'));

ALTER TABLE interview_sessions ADD CHECK (ended_at >= started_at);
ALTER TABLE interview_turns
  ADD CHECK (position > 0),
  ADD CHECK (score BETWEEN 1 AND 10),
  ADD CHECK (source IN ('ai', 'fallback'));
ALTER TABLE quiz_questions
  ADD CHECK (position > 0),
  ADD CHECK (cardinality(options) >= 2 AND correct_index BETWEEN 0 AND cardinality(options) - 1);
ALTER TABLE quiz_attempts ADD CHECK (submitted_at >= started_at);
ALTER TABLE quiz_answers ADD CHECK (selected_index >= 0);

ALTER TABLE articles
  ADD CHECK (jsonb_typeof(author) = 'object' AND author ?& ARRAY['name', 'role']),
  ADD CHECK (jsonb_typeof(sections) = 'array'),
  ADD CHECK (jsonb_typeof(metadata) = 'object');
ALTER TABLE jobs ADD CHECK (deadline >= posted_at);
ALTER TABLE contact_messages ADD CHECK (status IN ('new', 'open', 'closed', 'spam'));
ALTER TABLE uploaded_files ADD CHECK (size_bytes >= 0);

-- A revision is editable until it receives a publication timestamp.
-- Serialize case changes with publication so a check cannot change underneath a learner.
CREATE FUNCTION guard_published_exercise() RETURNS trigger LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
  published timestamptz;
BEGIN
  IF TG_TABLE_NAME = 'problem_versions' THEN
    published := OLD.published_at;
  ELSE
    IF TG_OP = 'UPDATE' AND (OLD.problem_id, OLD.revision) <> (NEW.problem_id, NEW.revision) THEN
      RAISE EXCEPTION 'Copy the case to a new revision instead of moving it' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
      SELECT published_at INTO published FROM problem_versions
        WHERE problem_id = NEW.problem_id AND revision = NEW.revision FOR UPDATE;
    ELSE
      SELECT published_at INTO published FROM problem_versions
        WHERE problem_id = OLD.problem_id AND revision = OLD.revision FOR UPDATE;
    END IF;
  END IF;
  IF published IS NOT NULL THEN
    RAISE EXCEPTION 'Published practice revisions are immutable' USING ERRCODE = '23514';
  END IF;
  IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
  RETURN NEW;
END;
$$;
CREATE TRIGGER freeze_version BEFORE UPDATE OR DELETE ON problem_versions
  FOR EACH ROW EXECUTE FUNCTION guard_published_exercise();
CREATE TRIGGER freeze_cases BEFORE INSERT OR UPDATE OR DELETE ON practice_cases
  FOR EACH ROW EXECUTE FUNCTION guard_published_exercise();

COMMIT;

'use strict';

const express = require('express');
const auth = require('../../middlewares/auth.middleware.cjs');
const { requireAdmin } = require('../../middlewares/admin.middleware.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');
const { learning, requireValue, uuid } = require('./learning.cjs');

function handle(query) {
  return async (req, res) => {
    res.set('Cache-Control', 'private, no-store');
    try {
      const data = await query(req, Number(req.user?.id));
      return sendSuccess(res, data ?? {});
    } catch (err) {
      if (err.publicStatus) return sendError(res, err.message, err.publicStatus);
      console.error('Database request failed', req.route.path, err.code);
      return sendError(res, 'Could not access your data. Please try again.', 503);
    }
  };
}

function routes(db) {
  const router = express.Router();
  const store = learning(db);
  const rows = async (sql, args = []) => (await db.query(sql, args)).rows;

  router.post('/contact', handle(async req => {
    const { firstName, lastName = '', email, institution = '', message } = req.body ?? {};
    const valid = (value, limit) => typeof value === 'string' && value.length <= limit && !value.includes('\0');
    requireValue(valid(firstName, 100) && firstName.trim() && valid(lastName, 100)
      && valid(email, 255) && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())
      && valid(institution, 200) && valid(message, 5000) && message.trim(), 'Check your name, email and message.');
    await db.query(`INSERT INTO contact_messages(first_name,last_name,email,institution,message)
      VALUES ($1,$2,$3,$4,$5)`, [firstName.trim(), lastName.trim() || null, email.trim(), institution.trim() || null, message.trim()]);
  }));

  router.use(auth, (req, res, next) => {
    if (req.get('X-Account-Id') !== String(req.user.id)) {
      return sendError(res, 'Session changed. Reload this page.', 409);
    }
    next();
  });
  router.get('/', handle((req, user) => store.state(user)));
  router.post('/import', handle((req, user) => store.importGuest(user, req.body ?? {})));
  router.put('/password', handle((req, user) => store.password(user, req.body ?? {})));
  router.put('/lessons', handle((req, user) => store.complete(user, req.body ?? {})));
  router.put('/lists/:list/:id', handle((req, user) => store.save(user, req.params, req.body ?? {})));
  router.put('/theme', handle((req, user) => store.theme(user, req.body ?? {})));
  router.get('/drafts/:id', handle((req, user) => store.draft(user, req.params.id)));
  router.put('/drafts/:id', handle((req, user) => store.saveDraft(user, req.params.id, req.body ?? {})));
  router.post('/attempts/:id', handle((req, user) => store.attempt(user, req.params.id, req.body ?? {})));

  router.get('/quizzes', handle((req, user) => rows(`
    SELECT q.title AS "Quiz", coalesce(c.title, 'General') AS "Course",
      (SELECT count(*) FROM quiz_questions WHERE quiz_id = q.id) AS "Questions",
      (SELECT count(*) FROM quiz_attempts WHERE quiz_id = q.id AND user_id = $1 AND submitted_at IS NOT NULL) AS "Completed attempts"
    FROM quizzes q LEFT JOIN courses c ON c.id = q.course_id
    WHERE q.is_published AND (q.course_id IS NULL OR c.is_published) ORDER BY q.title`, [user])));

  // Save only on an explicit learner action, using the database prompt and no audio.
  router.post('/interviews', handle(async (req, user) => {
    const { questionId, answer } = req.body ?? {};
    requireValue(uuid(questionId) && typeof answer === 'string' && answer.trim() && answer.length <= 12000 && !answer.includes('\0'));
    const result = await rows(`WITH prompt AS (
        SELECT category, question FROM interview_questions
        WHERE id = $2 AND is_published AND cardinality(voice_points) > 0
      ), session AS (
        INSERT INTO interview_sessions(user_id, role, mode, ended_at)
        SELECT $1, category, 'voice', now() FROM prompt RETURNING id
      ) INSERT INTO interview_turns(session_id, position, question, answer, source)
      SELECT session.id, 1, prompt.question, $3, 'fallback' FROM session, prompt RETURNING session_id`,
      [user, questionId, answer.trim()]);
    requireValue(result.length, 'Question not found.', 404);
  }));
  router.get('/interviews', handle((req, user) => rows(`
    SELECT t.question, t.answer, s.started_at AS "savedAt" FROM interview_sessions s
    JOIN interview_turns t ON t.session_id = s.id
    WHERE s.user_id = $1 AND s.mode = 'voice' ORDER BY s.started_at DESC LIMIT 10`, [user])));

  router.use('/admin', requireAdmin);
  router.get('/admin/users', handle(() => rows(`
    SELECT id AS "ID", name AS "Name", email AS "Email", role AS "Role",
      to_char(created_at, 'YYYY-MM-DD') AS "Joined" FROM users ORDER BY id DESC LIMIT 100`)));
  router.get('/admin/content', handle(() => rows(`
    SELECT 'Courses' AS "Collection", count(*) AS "Total", count(*) FILTER (WHERE is_published) AS "Published" FROM courses
    UNION ALL SELECT 'Lessons', count(*), count(*) FILTER (WHERE is_published) FROM lessons
    UNION ALL SELECT 'Problems', count(*), count(*) FILTER (WHERE is_published) FROM practice_problems
    UNION ALL SELECT 'Articles', count(*), count(*) FILTER (WHERE published_at <= now()) FROM articles
    UNION ALL SELECT 'Resources', count(*), count(*) FILTER (WHERE is_published) FROM resources
    UNION ALL SELECT 'Jobs', count(*), count(*) FILTER (WHERE is_published) FROM jobs
    UNION ALL SELECT 'Interviews', count(*), count(*) FILTER (WHERE is_published) FROM interview_questions
    UNION ALL SELECT 'Quizzes', count(*), count(*) FILTER (WHERE is_published) FROM quizzes`)));
  router.get('/admin/analytics', handle(() => rows(`
    SELECT 'Accounts' AS "Metric", count(*) AS "Total" FROM users
    UNION ALL SELECT 'Completed lessons', count(*) FROM lesson_completions
    UNION ALL SELECT 'Practice runs', count(*) FROM practice_attempts WHERE mode = 'run'
    UNION ALL SELECT 'Practice submissions', count(*) FROM practice_attempts WHERE mode = 'submit'
    UNION ALL SELECT 'Personal solves', count(*) FROM practice_solves
    UNION ALL SELECT 'Saved jobs', count(*) FROM saved_jobs
    UNION ALL SELECT 'Pinned resources', count(*) FROM pinned_resources
    UNION ALL SELECT 'Active subscriptions', count(*) FROM user_subscriptions WHERE status = 'active' AND expires_at > now()`)));
  router.get('/admin/contact', handle(() => rows(`
    SELECT to_char(created_at, 'YYYY-MM-DD') AS "Received", concat_ws(' ', first_name,last_name) AS "Sender",
      email AS "Email", institution AS "Institution", message AS "Message"
    FROM contact_messages ORDER BY created_at DESC LIMIT 50`)));
  return router;
}

module.exports = { routes };

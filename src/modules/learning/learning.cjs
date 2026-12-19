'use strict';

// All user IDs come from the verified access token. Use the client's ID only
// to reject stale requests from a tab whose account has changed.
const validKey = value => typeof value === 'string' && /^[a-zA-Z0-9_-]{1,160}$/.test(value);
const uuid = value => typeof value === 'string' && /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(value);
const publishedProblem = `SELECT 1 FROM practice_problems p
  WHERE p.id = $2 AND p.is_published AND EXISTS (
    SELECT 1 FROM problem_versions v WHERE v.problem_id = p.id AND v.published_at <= now())`;

function requireValue(condition, message = 'Invalid request.', status = 400) {
  if (!condition) throw Object.assign(new Error(message), { publicStatus: status });
}

// These are fixed SQL identifiers, never supplied by a request.
const lists = new Map([
  ['jobs', { table: 'saved_jobs', column: 'job_id', catalog: 'jobs' }],
  ['pins', { table: 'pinned_resources', column: 'resource_id', catalog: 'resources' }],
  ['solved', { table: 'practice_solves', column: 'problem_id', catalog: 'practice_problems' }],
]);

function learning(db) {
  async function state(user) {
    const { rows } = await db.query(`
      SELECT
        (SELECT created_at FROM users WHERE id = $1) AS "joined",
        ARRAY(SELECT job_id FROM saved_jobs WHERE user_id = $1 ORDER BY created_at) AS jobs,
        ARRAY(SELECT resource_id FROM pinned_resources WHERE user_id = $1 ORDER BY created_at) AS pins,
        ARRAY(SELECT problem_id FROM practice_solves WHERE user_id = $1 ORDER BY solved_at) AS solved,
        ARRAY(SELECT badge_code FROM user_badges WHERE user_id = $1 ORDER BY awarded_at) AS badges,
        (SELECT preferences->'darkMode' FROM user_profile WHERE user_id = $1) AS "darkMode",
        coalesce((SELECT jsonb_agg(jsonb_build_object(
          'key', cc.slug || '/' || l.slug, 'at', d.completed_at, 'xp', d.xp
        ) ORDER BY d.completed_at, l.id)
        FROM lesson_completions d JOIN lessons l ON l.id = d.lesson_id
        JOIN course_catalog cc ON cc.course_id = l.course_id WHERE d.user_id = $1), '[]') AS lessons`, [user]);
    return rows[0];
  }

  async function complete(user, { course, lesson }) {
    requireValue(validKey(course) && validKey(lesson));
    const { rows } = await db.query(`
      WITH target AS (
        SELECT l.id FROM lessons l JOIN course_catalog cc ON cc.course_id = l.course_id
        JOIN courses c ON c.id = cc.course_id
        WHERE cc.slug = $2 AND l.slug = $3 AND c.is_published AND l.is_published
      ), added AS (
        INSERT INTO lesson_completions(user_id, lesson_id)
        SELECT $1, id FROM target ON CONFLICT DO NOTHING RETURNING lesson_id
      ) SELECT id FROM target`, [user, course, lesson]);
    requireValue(rows.length, 'Lesson not found.', 404);
  }

  async function save(user, { list, id }, { saved }) {
    requireValue(lists.has(list) && validKey(id) && typeof saved === 'boolean');
    const { table, column, catalog } = lists.get(list);
    if (!saved) {
      await db.query(`DELETE FROM ${table} WHERE user_id = $1 AND ${column} = $2`, [user, id]);
      return;
    }
    const solved = list === 'solved';
    const check = solved ? publishedProblem : `SELECT 1 FROM ${catalog} WHERE id = $2 AND is_published`;
    const { rows } = await db.query(`
      WITH target AS (${check}), added AS (
        INSERT INTO ${table}(user_id, ${column}${solved ? ', source' : ''})
        SELECT $1, $2${solved ? ", 'manual'" : ''} FROM target ON CONFLICT DO NOTHING
      ) SELECT 1 FROM target`, [user, id]);
    requireValue(rows.length, 'Item not found.', 404);
  }

  async function draft(user, id) {
    requireValue(validKey(id));
    const { rows } = await db.query(`SELECT code, lock_version AS version FROM practice_drafts
      WHERE user_id = $1 AND problem_id = $2`, [user, id]);
    return rows[0] ?? { code: null, version: 0 };
  }

  async function saveDraft(user, id, { code, version }) {
    requireValue(validKey(id) && Number.isSafeInteger(version) && version >= 0);
    requireValue(typeof code === 'string' && !code.includes('\0') && Buffer.byteLength(code) <= 65536,
      'Draft must be text up to 64 KB.');
    const sql = version === 0
      ? `INSERT INTO practice_drafts(user_id, problem_id, code)
          SELECT $1, $2, $3 WHERE EXISTS (${publishedProblem}) ON CONFLICT DO NOTHING`
      : `UPDATE practice_drafts SET code = $3, updated_at = now(), lock_version = lock_version + 1
          WHERE user_id = $1 AND problem_id = $2 AND lock_version = $4 AND EXISTS (${publishedProblem})`;
    const params = [user, id, code];
    if (version) params.push(version);
    const { rows } = await db.query(sql + ' RETURNING lock_version AS version', params);
    requireValue(rows.length, 'Draft changed elsewhere or exercise unavailable. Copy your code before reloading.', 409);
    return rows[0];
  }

  // A browser result is an activity record, never a trusted grade. Compute the
  // outcome from the full ordered case list. Do not accept logs, source or XP.
  async function attempt(user, id, body) {
    const { requestId, revision, mode, duration, statuses, interruption } = body;
    requireValue(validKey(id) && uuid(requestId) && Number.isSafeInteger(revision) && revision > 0);
    requireValue(['run', 'submit'].includes(mode) && Number.isInteger(duration) && duration >= 0 && duration <= 2147483647);
    requireValue(Array.isArray(statuses) && statuses.every(s => ['passed', 'failed', 'error'].includes(s)));
    requireValue(interruption == null || (['error', 'stopped', 'timeout'].includes(interruption) && !statuses.length));
    const outcome = interruption ?? (statuses.includes('error') ? 'error' : statuses.includes('failed') ? 'failed' : 'passed');
    const { rows } = await db.query(`
      WITH eligible AS (
        SELECT v.problem_id FROM problem_versions v JOIN practice_problems p ON p.id = v.problem_id
        WHERE p.is_published AND v.problem_id = $2 AND v.revision = $3 AND v.published_at <= now()
          AND v.kind IN ('java', 'sql')
          AND ($9 OR (cardinality($8::text[]) > 0 AND cardinality($8::text[]) = (
            SELECT count(*) FROM practice_cases c WHERE c.problem_id = $2
            AND c.revision = $3 AND ($5 = 'submit' OR c.position <= 2))))
      ), added AS (
        INSERT INTO practice_attempts(user_id, problem_id, revision, request_id, mode, outcome, duration_ms)
        SELECT $1, problem_id, $3, $4, $5, $6, $7 FROM eligible
        ON CONFLICT (user_id, request_id) DO NOTHING RETURNING id, problem_id, revision, mode, outcome, user_id
      ), results AS (
        INSERT INTO practice_case_results(attempt_id, problem_id, revision, position, status)
        SELECT a.id, a.problem_id, a.revision, r.position, r.status FROM added a
        CROSS JOIN unnest($8::text[]) WITH ORDINALITY AS r(status, position)
      ), solved AS (
        INSERT INTO practice_solves(user_id, problem_id, source)
        SELECT user_id, problem_id, 'browser' FROM added WHERE mode = 'submit' AND outcome = 'passed'
        ON CONFLICT DO NOTHING
      ) SELECT 1 FROM eligible`,
      [user, id, revision, requestId, mode, outcome, duration, statuses, Boolean(interruption)]);
    requireValue(rows.length, 'Check the exercise revision and case count.');
  }

  // Merge only explicitly selected browser IDs. XP and timestamps are assigned by
  // PostgreSQL. Unpublished or retired content is skipped and guest data is retained.
  async function importGuest(user, { lessons, jobs, pins, solved }) {
    requireValue([lessons, jobs, pins, solved].every(list => Array.isArray(list)
      && list.length <= 1000 && list.every(value => typeof value === 'string' && value.length <= 321 && !value.includes('\0'))));
    const { rows } = await db.query(`
      WITH completed AS (
        INSERT INTO lesson_completions(user_id, lesson_id)
        SELECT $1, l.id FROM lessons l JOIN course_catalog cc ON cc.course_id = l.course_id
        JOIN courses c ON c.id = cc.course_id
        WHERE c.is_published AND l.is_published AND (cc.slug || '/' || l.slug) = ANY($2::text[])
        ON CONFLICT DO NOTHING RETURNING 1
      ), saved AS (
        INSERT INTO saved_jobs(user_id, job_id)
        SELECT $1, id FROM jobs WHERE is_published AND id = ANY($3::text[]) ON CONFLICT DO NOTHING RETURNING 1
      ), pinned AS (
        INSERT INTO pinned_resources(user_id, resource_id)
        SELECT $1, id FROM resources WHERE is_published AND id = ANY($4::text[]) ON CONFLICT DO NOTHING RETURNING 1
      ), checked AS (
        INSERT INTO practice_solves(user_id, problem_id, source)
        SELECT $1, id, 'manual' FROM practice_problems WHERE is_published AND id = ANY($5::text[])
        ON CONFLICT DO NOTHING RETURNING 1
      ) SELECT ((SELECT count(*) FROM completed) + (SELECT count(*) FROM saved)
        + (SELECT count(*) FROM pinned) + (SELECT count(*) FROM checked))::int AS added`,
      [user, lessons, jobs, pins, solved]);
    return rows[0];
  }

  async function password(user, { current, replacement }) {
    const bcrypt = require('bcryptjs');
    requireValue(typeof current === 'string' && typeof replacement === 'string' && current !== replacement
      && replacement.length >= 8 && Buffer.byteLength(replacement) <= 72, 'Use a different password of at least 8 characters and at most 72 bytes.');
    const { rows } = await db.query('SELECT password FROM users WHERE id = $1', [user]);
    requireValue(rows.length && await bcrypt.compare(current, rows[0].password), 'Current password is incorrect.', 403);
    const hash = await bcrypt.hash(replacement, 12);
    const result = await db.query(`WITH changed AS (
        UPDATE users SET password = $2 WHERE id = $1 AND password = $3 RETURNING id
      ), revoked AS (
        DELETE FROM user_tokens WHERE user_id IN (SELECT id FROM changed)
      ) SELECT id FROM changed`, [user, hash, rows[0].password]);
    requireValue(result.rows.length, 'Account changed. Sign in again.', 409);
  }

  async function theme(user, { darkMode }) {
    requireValue(typeof darkMode === 'boolean');
    await db.query(`INSERT INTO user_profile(user_id) VALUES ($1) ON CONFLICT DO NOTHING`, [user]);
    await db.query(`UPDATE user_profile SET preferences = preferences || jsonb_build_object('darkMode', $2::boolean),
      updated_at = now() WHERE user_id = $1`, [user, darkMode]);
  }

  return { state, importGuest, password, complete, save, draft, saveDraft, attempt, theme };
}

module.exports = { learning, requireValue, uuid };

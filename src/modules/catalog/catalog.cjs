// Public content queries. Never join learner data into shared catalog responses.
function catalog(db) {
  const rows = async (sql, params = []) => (await db.query(sql, params)).rows;
  const first = async (sql, params) => (await rows(sql, params))[0];

  function courses() {
    return rows(`
      SELECT c.id, cc.slug, c.title, coalesce(c.description, '') AS description,
        coalesce(cc.level_label, c.level) AS level, cc.icon, cc.tags AS topics,
        coalesce(jsonb_agg(jsonb_build_object(
          'slug', l.slug, 'title', l.title, 'readTime', l.read_time, 'description', l.description
        ) ORDER BY l.position) FILTER (WHERE l.id IS NOT NULL), '[]') AS lessons
      FROM course_catalog cc JOIN courses c ON c.id = cc.course_id
      LEFT JOIN lessons l ON l.course_id = c.id AND l.is_published
      WHERE c.is_published
      GROUP BY c.id, cc.course_id ORDER BY cc.position, cc.slug`);
  }

  function lesson(course, slug) {
    return first(`
      SELECT l.slug, l.title, l.description, l.category, l.author, l.keywords,
        l.read_time AS "readTime", coalesce(to_char(l.published_at AT TIME ZONE 'UTC', 'YYYY-MM-DD'), '') AS date,
        coalesce(jsonb_agg(jsonb_build_object('id', s.anchor, 'title', s.title, 'content', s.content)
          ORDER BY s.position) FILTER (WHERE s.anchor IS NOT NULL), '[]') AS sections
      FROM course_catalog cc JOIN courses c ON c.id = cc.course_id
      JOIN lessons l ON l.course_id = c.id
      LEFT JOIN lesson_sections s ON s.lesson_id = l.id
      WHERE c.is_published AND l.is_published AND cc.slug = $1 AND l.slug = $2
      GROUP BY l.id`, [course, slug]);
  }

  function tracks() {
    return rows('SELECT slug, label FROM practice_tracks ORDER BY position');
  }

  // Choose the same revision in the list and detail, including scheduled publication.
  const publishedProblem = `
    FROM practice_problems p JOIN practice_tracks t ON t.slug = p.track_slug
    JOIN LATERAL (
      SELECT * FROM problem_versions
      WHERE problem_id = p.id AND published_at <= now()
      ORDER BY published_at DESC, revision DESC LIMIT 1
    ) v ON true
    WHERE p.is_published`;
  const summary = `p.id, p.track_slug AS track, p.company, p.topics, p.resource_url AS resource,
    v.title, v.difficulty`;

  function practice() {
    return rows(`SELECT ${summary} ${publishedProblem} ORDER BY t.position, p.position`);
  }

  async function problem(track, id) {
    const record = await first(`
      SELECT ${summary}, v.revision, p.company_url AS "companyUrl", t.label AS "trackLabel",
        v.task, v.description, v.examples, v.constraints, v.hints, v.solution,
        v.kind, v.starter, v.reference_code, v.review_criteria,
        (SELECT jsonb_agg(jsonb_build_object(
           'name', name, CASE WHEN v.kind = 'java' THEN 'expression' ELSE 'setup' END, input,
           'expected', expected) ORDER BY position)
         FROM practice_cases WHERE problem_id = p.id AND revision = v.revision) AS cases
      ${publishedProblem} AND t.slug = $1 AND p.id = $2`, [track, id]);
    if (!record) return;
    const { kind, starter, reference_code, review_criteria, cases, ...problem } = record;
    // These cases and solutions are public teaching material used by the browser runner.
    const exercise = { kind, starter };
    if (kind === 'java') Object.assign(exercise, { tests: cases, reference: reference_code });
    if (kind === 'sql') exercise.cases = cases;
    if (kind === 'review') exercise.criteria = review_criteria;
    return { problem, exercise };
  }

  const articleCard = `slug, title, excerpt, author, tags, metadata->>'kind' AS kind,
    to_char(published_at AT TIME ZONE 'UTC', 'FMMonth FMDD, YYYY') AS "publishedAt", read_time AS "readTime", cover_image AS "coverImage",
    cover_theme AS "coverTheme", coalesce(metadata->'highlights','[]') AS highlights`;

  function articles() {
    return rows(`SELECT ${articleCard} FROM articles
      WHERE published_at <= now() ORDER BY published_at DESC, position, slug`);
  }

  async function article(slug) {
    const row = await first(`SELECT ${articleCard}, sections, metadata
      FROM articles WHERE slug = $1 AND published_at <= now()`, [slug]);
    if (!row) return;
    const { metadata, ...content } = row;
    return { ...metadata, ...content };
  }

  function jobs() {
    return rows(`SELECT id, title, company, company_logo AS "companyLogo", company_color AS "companyColor",
      location, type, experience, salary, batch, source, source_url AS "sourceUrl", posted_at AS "postedAt",
      deadline, tags, description, requirements, verified, featured
      FROM jobs WHERE is_published ORDER BY posted_at DESC NULLS LAST, id`);
  }

  function resources() {
    return rows(`SELECT id, title, url, category, description, tags, pricing FROM resources
      WHERE is_published ORDER BY position, id`);
  }

  async function questions() {
    const categories = await rows(`SELECT category, jsonb_agg(jsonb_build_object(
      'q', question, 'a', answer, 'example', example) ORDER BY position, id) AS questions
      FROM interview_questions WHERE is_published AND cardinality(voice_points) = 0 GROUP BY category`);
    return Object.fromEntries(categories.map(row => [row.category, row.questions]));
  }

  function voiceQuestions() {
    return rows(`SELECT id, category, question, answer AS "suggestedAnswer", voice_points AS "expectedKeyPoints"
      FROM interview_questions WHERE is_published AND cardinality(voice_points) > 0 ORDER BY position, id`);
  }

  return { courses, lesson, tracks, practice, problem, articles, article, jobs, resources, questions, voiceQuestions };
}

module.exports = { catalog };

// Run with node prisma/design/verify.cjs. Always uses an in-memory PostgreSQL instance.
const assert = require('node:assert/strict');
const path = require('node:path');
const { readFileSync } = require('node:fs');

const client = path.resolve(process.env.CLIENT_PROJECT_DIR || path.join(__dirname, '../../../backendstack-client'));
const fromClient = name => require(require.resolve(name, { paths: [client] }));
const { loadCatalog } = require('./catalog-seed.cjs');
const { PGlite } = fromClient('@electric-sql/pglite');
const read = file => readFileSync(path.join(__dirname, file), 'utf8');
const baseline = read('00-empty-only.sql');
const modules = read('01-modules.sql');


// Exercise the same queries as Express, including every runnable Java and SQL case.
async function checkCatalog(db) {
  const { catalog } = require('../../src/modules/catalog/catalog.cjs');
  const api = catalog(db);
  const data = name => require(path.join(client, 'src', name));
  const { getAllCourses, getCourseSlugForCourse } = data('data/content/courses/index.ts');
  const { problems, companies } = data('features/practice/problems.ts');
  const { exerciseFor } = data('features/practice/exercises/index.ts');
  const { articles } = data('data/content/articles/index.ts');

  const lessons = getAllCourses();
  assert.equal((await api.courses()).flatMap(course => course.lessons).length, lessons.length);
  for (const lesson of lessons) {
    const result = await api.lesson(getCourseSlugForCourse(lesson), lesson.slug);
    assert.deepEqual(result.sections, lesson.sections, lesson.slug);
    assert.equal(result.title, lesson.title);
  }
  const tracks = await api.tracks();
  assert.deepEqual(tracks, data('features/practice/tracks.ts').tracks);
  const list = await api.practice();
  assert.equal(list.length, problems.length);
  assert.ok(list.every(row => !('solution' in row) && !('starter' in row)));
  for (const p of problems) {
    const result = await api.problem(p.track, p.id);
    assert.deepEqual(result.exercise, exerciseFor(p), p.id);
    assert.deepEqual(result.problem, {
      ...p, revision: 1, companyUrl: companies[p.company], trackLabel: tracks.find(t => t.slug === p.track).label,
    });
  }
  assert.equal((await api.articles()).length, articles.length);
  for (const article of articles) {
    const result = await api.article(article.slug);
    assert.deepEqual(result.sections, article.sections);
    assert.equal(result.publishedAt, article.publishedAt);
  }
  assert.equal((await api.voiceQuestions()).length, 3);
  assert.deepEqual(await api.questions(), data('features/interview-prep/data/questions.ts').questions);
  assert.deepEqual(await api.resources(), data('features/resources/data/resourcesData.ts').developerResources);
  assert.deepEqual((await api.jobs()).map(j => j.id), data('features/jobs/data/jobsData.ts').curatedJobs.map(j => j.id));
  assert.equal(await api.problem('wrong-track', problems[0].id), undefined);

  // Changes must be visible on the next read and drafts must stay private.
  await db.exec('BEGIN');
  try {
    await db.query('UPDATE practice_problems SET is_published = false WHERE id = $1', [problems[0].id]);
    assert.equal(await api.problem(problems[0].track, problems[0].id), undefined);
    assert.equal((await api.practice()).length, problems.length - 1);
    await db.query('UPDATE courses SET is_published = false');
    assert.equal(await api.lesson(getCourseSlugForCourse(lessons[0]), lessons[0].slug), undefined);
    await db.query("UPDATE articles SET published_at = now() + interval '1 day'");
    assert.equal((await api.articles()).length, 0);
    assert.equal(await api.article(articles[0].slug), undefined);
  } finally {
    await db.exec('ROLLBACK');
  }
  console.log('Passed full catalog round trip and publication checks');
}

async function checkRules(db, lesson) {
  const reject = (sql, code, params = []) => assert.rejects(db.query(sql, params), { code });
  await db.exec(`
    INSERT INTO users (id, email, password) VALUES
      (10, 'one@example.test', 'fixture'), (11, 'two@example.test', 'fixture');
  `);
  const completion = 'INSERT INTO lesson_completions(user_id, lesson_id) VALUES (10, $1)';
  await db.query(completion, [lesson]);
  await reject(completion, '23505', [lesson]);
  await reject('DELETE FROM lessons WHERE id = $1', '23001', [lesson]);

  // Create two valid revisions so a mixed result cannot fail simply due to a missing case.
  const { rows: [test] } = await db.query('SELECT * FROM practice_cases WHERE position = 1 LIMIT 1');
  const problem = [test.problem_id];
  await db.query(`INSERT INTO problem_versions
    (problem_id, revision, title, difficulty, kind, task, description, examples, constraints,
     hints, starter, solution, reference_code, review_criteria)
    SELECT problem_id, 2, title, difficulty, kind, task, description, examples, constraints,
      hints, starter, solution, reference_code, review_criteria
    FROM problem_versions WHERE problem_id = $1 AND revision = 1`, problem);
  await db.query(`INSERT INTO practice_cases SELECT problem_id, 2, position, name, input, expected
    FROM practice_cases WHERE problem_id = $1 AND revision = 1`, problem);
  await reject("UPDATE problem_versions SET hints = ARRAY['only one'] WHERE problem_id = $1 AND revision = 2", '23514', problem);
  await db.query('UPDATE problem_versions SET published_at = now() WHERE problem_id = $1 AND revision = 2', problem);
  await reject("UPDATE problem_versions SET title = 'changed' WHERE problem_id = $1", '23514', problem);
  await reject("UPDATE practice_cases SET name = 'changed' WHERE problem_id = $1", '23514', problem);
  const { rows: [attempt] } = await db.query(`INSERT INTO practice_attempts
    (user_id, request_id, problem_id, revision, mode, outcome)
    VALUES (10, gen_random_uuid(), $1, 1, 'run', 'failed') RETURNING id, request_id`, problem);
  await reject(`INSERT INTO practice_attempts(user_id, request_id, problem_id, revision, mode, outcome)
    VALUES (10, $2, $1, 1, 'run', 'failed')`, '23505', [...problem, attempt.request_id]);
  const result = `INSERT INTO practice_case_results(attempt_id, problem_id, revision, position, status)
    VALUES ($1, $2, $3, 1, 'failed')`;
  await reject(result, '23503', [attempt.id, test.problem_id, 2]);
  await db.query(result, [attempt.id, test.problem_id, 1]);

  await db.exec(`INSERT INTO quizzes(title) VALUES ('Java');
    INSERT INTO quiz_questions(quiz_id, position, prompt, options, correct_index)
    SELECT id, 1, 'Pick a JVM language', ARRAY['Java','C'], 0 FROM quizzes WHERE title='Java';`);
  await reject('UPDATE quiz_questions SET correct_index = 2', '23514');
  await db.exec(`INSERT INTO interview_sessions(user_id, role, mode) VALUES (10, 'Backend', 'voice')`);
  await reject(`INSERT INTO interview_turns(session_id, position, question, source, score)
    SELECT id, 1, 'Question', 'ai', 11 FROM interview_sessions`, '23514');
  console.log('Passed progress, version, attempt, quiz and interview checks');

  await db.query('UPDATE practice_problems SET is_published = (id = $1)', problem);
  const { rows: progress } = await db.query(read('course-progress.sql'), [10]);
  assert.equal(progress.reduce((sum, row) => sum + row.xp, 0), 50);
  const { rows: other } = await db.query(read('course-progress.sql'), [11]);
  assert.ok(other.every(row => row.completed === 0));
  const list = read('practice-list.sql');
  const { rows: guest } = await db.query(list, [null, null]);
  assert.equal(guest.length, 1);
  assert.equal(guest[0].revision, 2);
  assert.equal(guest[0].solved, false);
  await db.query("INSERT INTO practice_solves(user_id, problem_id, source) VALUES (10, $1, 'manual')", problem);
  assert.equal((await db.query(list, [10, guest[0].track_slug])).rows[0].solved, true);
  assert.equal((await db.query(list, [11, null])).rows[0].solved, false);
  console.log('Passed course progress and practice list queries');

  const preflight = await db.exec(read('preflight.sql'));
  const issues = preflight.find(item => item.rows[0]?.issue);
  assert.ok(issues && issues.rows.every(row => Number(row.total) === 0));
  await db.exec(read('02-billing-guards.sql'));
  await db.exec(`INSERT INTO subscription_plans(name, display_name, price_inr, duration_days)
      VALUES ('fixture', 'Fixture', 100, 30);
    INSERT INTO payments(user_id, plan_id, razorpay_order_id, amount_inr, status)
      SELECT 10, id, 'fixture', 100, 'paid' FROM subscription_plans;
    INSERT INTO payment_events(event_id, event_type, payment_id)
      SELECT 'event', 'payment.captured', id FROM payments;`);
  await reject("INSERT INTO payment_events(event_id, event_type) VALUES ('event', 'payment.captured')", '23505');
  const grant = `INSERT INTO user_subscriptions(user_id, plan_id, payment_id, expires_at)
    SELECT $1, plan_id, id, now() + interval '30 days' FROM payments`;
  await reject(grant, '23503', [11]);
  await db.query(grant, [10]);
  await reject(`INSERT INTO user_subscriptions(user_id, plan_id, expires_at)
    SELECT 10, plan_id, now() + interval '1 day' FROM payments`, '23505');
  await db.exec("UPDATE user_subscriptions SET status = 'expired'");
  await reject(grant, '23505', [10]);
  console.log('Passed event deduplication and optional subscription checks');
}

async function checkExistingSupport() {
  // Extract just the original DDL without importing the migration that opens a real connection.
  const script = read('../../src/database/migrations/create_support_tables.cjs');
  const ddl = script.match(/pool\.query\(\x60([\s\S]*?)\x60\)/);
  assert.ok(ddl, 'Check the legacy support migration fixture');
  const db = new PGlite();
  try {
    await db.exec(baseline);
    await db.exec(ddl[1]);
    await db.exec(`INSERT INTO support_feedback(feedback) VALUES ('fixture');
      INSERT INTO support_gift_cards(code) VALUES ('fixture');`);
    await db.exec(modules);
    const { rows } = await db.query(`SELECT feedback, g.status FROM support_feedback CROSS JOIN support_gift_cards g`);
    assert.deepEqual(rows, [{ feedback: 'fixture', status: 'pending' }]);
    console.log('Passed upgrade with existing support tables and records');
  } finally {
    await db.close();
  }
}

async function verify() {
  const db = new PGlite();
  try {
    await db.exec('CREATE TABLE users (id uuid PRIMARY KEY)');
    await assert.rejects(db.exec(modules), /Expected public.users.id to be integer/);
    await db.exec('ROLLBACK; DROP TABLE users;');
    await db.exec(baseline);
    await db.exec(modules);
    const tables = await db.query("SELECT tablename FROM pg_tables WHERE schemaname = 'public'");
    const models = [...read('../schema.prisma').matchAll(/^model (\w+) /gm)].map(m => m[1] === 'migrations' ? '_migrations' : m[1]);
    assert.deepEqual(tables.rows.map(row => row.tablename).sort(), models.filter(name => name !== 'lesson_visits').sort());
    console.log('Verified legacy ID guard and', tables.rows.length, 'base tables');
    const lesson = await db.transaction(tx => loadCatalog(tx));
    await db.exec(read('03-blog-drafts.sql'));
    await db.exec(read('03-blog-drafts.sql'));
    const drafts = await db.query('SELECT slug FROM articles WHERE published_at IS NULL');
    assert.equal(drafts.rows.length, 7);
    await db.exec(read('04-voice-prompts.sql'));
    await db.exec(read('04-voice-prompts.sql'));
    await checkCatalog(db);
    await db.exec(read('05-access.sql'));
    const { install } = require('../curriculum/install.cjs');
    await db.transaction(async tx => {
      const connection = { query: (sql,args) => sql.includes('CREATE FUNCTION bs.submit_quiz') ? tx.exec(sql) : tx.query(sql,args) };
      const result = await install(connection);
      assert.equal(result.reservation.modules,20);
      assert.deepEqual(result.databases, { modules: 2, newLessons: 14, quizzes: 2 });
      assert((await install(connection)).alreadyInstalled);
    });
    await db.transaction(tx => require('./resources-install.cjs').install(tx));
    const updated=await db.query("SELECT tablename FROM pg_tables WHERE schemaname = 'public'");
    assert.deepEqual(updated.rows.map(row=>row.tablename).sort(),models.sort());
    const api = require('../../src/modules/catalog/catalog.cjs').catalog(require('./test-runtime.cjs').testRuntime(db));
    const courses = await api.courses();
    assert(!courses.some(course => course.slug === 'python'));
    // Simulate an older install and check that retiring the course preserves progress.
    await db.exec('BEGIN');
    try {
      await db.exec(`
        INSERT INTO users(id,email,password) VALUES (90,'retired@example.test','fixture');
        WITH course AS (
          INSERT INTO courses(title,is_published) VALUES ('Python Development',true) RETURNING id
        )
        INSERT INTO course_catalog(course_id,slug,position) SELECT id,'python',999 FROM course;
        INSERT INTO lessons(course_id,slug,position,title,description,category,author,read_time,is_published)
          SELECT course_id,'intro',1,'Intro','Intro','Python Development','Editor','2 min',true
          FROM course_catalog WHERE slug='python';
        INSERT INTO lesson_completions(user_id,lesson_id)
          SELECT 90,id FROM lessons WHERE slug='intro' AND category='Python Development';
      `);
      await db.exec(read('09-retire-python.sql'));
      await db.exec(read('09-retire-python.sql'));
      const retired = await db.query(`SELECT c.deleted_at IS NOT NULL AND NOT c.is_published
        AND l.deleted_at IS NOT NULL AND NOT l.is_published AS archived
        FROM lesson_completions d JOIN lessons l ON l.id=d.lesson_id
        JOIN courses c ON c.id=l.course_id WHERE d.user_id=90`);
      assert.deepEqual(retired.rows,[{ archived:true }]);
    } finally {
      await db.exec('ROLLBACK');
    }
    const plan = require('../curriculum/catalog.cjs').build();
    const path = courses.filter(course => plan.tracks.some(t => t.slug === course.slug));
    assert.deepEqual(path.map(c => c.slug), plan.tracks.map(t => t.slug));
    assert.equal(path.find(c => c.slug === 'java').lessons.length, 60);
    assert.equal(path.reduce((sum, c) => sum + c.lessons.length, 0), 146);

    // Check lesson links against the catalog visible to a learner, including
    // destinations imported by earlier migrations and the incident sidebars.
    const destinations = new Set(['/quizzes', '/interview-prep', '/labs/reservation-lab.zip', '/practice']);
    for (const course of courses) {
      for (const lesson of course.lessons) destinations.add('/courses/' + course.slug + '/' + lesson.slug);
    }
    for (const p of await api.practice()) destinations.add('/practice/' + p.track + '/' + p.id);
    const added = [];
    for (const track of require('../curriculum/database-courses.cjs').courses) {
      const course = courses.find(c => c.slug === track.slug);
      assert.deepEqual(course.lessons.map(l => l.slug), track.lessons.map(l => l.slug));
      for (const source of track.lessons) {
        const lesson = await api.lesson(track.slug, source.slug);
        assert.equal(lesson.title, source.title);
        assert.deepEqual(lesson.sections.map(s => s.id), ['concept', 'experiment', 'review']);
        assert(lesson.sections[1].content.includes(source.code));
        added.push(lesson);
      }
    }
    for (const lesson of [...plan.lessons, ...plan.extensions, ...added]) {
      for (const section of lesson.sections) {
        for (const [, href] of section.content.matchAll(/\]\((\/[^)]+)\)/g)) {
          assert(destinations.has(href), lesson.slug + ' points to missing content at ' + href);
        }
      }
    }
    for (const p of require('../curriculum/practice.cjs')) {
      const published=await api.problem(p.track,p.id);
      assert.equal((published.exercise.tests??published.exercise.cases).length,p.checks.length);
      assert(await api.lesson(...p.resource.split('/').slice(2)));
    }
    const cases = (await api.articles()).filter(card => card.kind === 'incident');
    assert.equal(cases.length, 8);
    for (const card of cases) {
      const article = await api.article(card.slug);
      assert(article.sections.length);
      assert(destinations.has('/courses/' + article.lesson), card.slug);
    }
    console.log('Passed curriculum installation, second run, published labs and articles');
    await require('./check-learning.cjs').checkLearning(db);
    await checkRules(db, lesson);
  } finally {
    await db.close();
  }
  await checkExistingSupport();
}

verify().catch(error => {
  console.error(error.code, error.message, error.detail ?? '', error.stack?.split('\n').slice(1, 4).join('\n'));
  process.exitCode = 1;
});

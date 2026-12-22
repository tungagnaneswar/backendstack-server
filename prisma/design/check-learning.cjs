const assert = require('node:assert/strict');
// Exercise the Express boundary with isolated users, real JWT middleware and in-memory PostgreSQL.
async function checkLearning(db) {
  const { randomUUID } = require('node:crypto');
  const express = require('express');
  const jwt = require('jsonwebtoken');
  const { routes } = require('../../src/modules/learning/learning.routes.cjs');
  const secret = process.env.JWT_SECRET = randomUUID();
  const app = express();
  app.use(express.json());
  app.use(routes(require('./test-runtime.cjs').testRuntime(db)));
  await db.exec("INSERT INTO users(id,email,password) VALUES (71,'alice@example.test','fixture'),(72,'bob@example.test','fixture')");
  await db.exec("INSERT INTO users(id,email,password,role,permissions) VALUES(73,'admin@example.test','fixture','admin',ARRAY['users','analytics','content','support'])");
  const sessions = {};
  async function signIn(user) {
    sessions[user] = randomUUID();
    await db.query("INSERT INTO user_tokens(id,user_id,refresh_token,expires_at) VALUES ($1,$2,$3,now()+interval '1 day')",
      [sessions[user],user,randomUUID()]);
  }
  for (const id of [71,72,73]) await signIn(id);
  const server = await new Promise(resolve => {
    const listener = app.listen(0, '127.0.0.1', () => resolve(listener));
  });
  async function request(path, { method = 'GET', user = 71, expected = 200, body, header = user } = {}) {
    const token = jwt.sign({ id: user, sid: sessions[user], type: 'access' }, secret, { expiresIn: '5m' });
    const response = await fetch('http://127.0.0.1:' + server.address().port + path, {
      method, headers: {
        'Content-Type': 'application/json', 'X-Account-Id': String(header),
        Authorization: user ? 'Bearer ' + token : '',
      }, body: JSON.stringify(body),
    });
    const result = await response.json();
    assert.equal(response.status, expected, method + ' ' + path + ' ' + JSON.stringify(result).slice(0, 130));
    return result.data;
  }
  const put = (path, body, expected) => request(path, { method: 'PUT', body, expected });
  const post = (path, body, expected) => request(path, { method: 'POST', body, expected });
  try {
    await request('/', { user: 0, expected: 401 });
    await request('/', { header: 72, expected: 409 });
    const lesson = { course: 'java', lesson: 'first-java-program', xp: 999, user: 72 };
    await put('/lessons', lesson);
    await put('/lessons', lesson);
    await put('/lessons', { course: 'java', lesson: 'missing' }, 404);
    const id = 'track-order';
    for (const [list, key] of [['jobs','job-01'],['pins','dev-java'],['solved',id]]) {
      const path = '/lists/' + list + '/' + key;
      await put(path, { saved: true });
      await put(path, { saved: true });
      assert.deepEqual((await request('/'))[list], [key]);
      await put(path, { saved: false });
      assert.deepEqual((await request('/'))[list], []);
    }
    await put('/lists/unknown/job-01', { saved: true }, 400);
    await put('/lists/jobs/missing', { saved: true }, 404);
    await put('/theme', { darkMode: true });
    assert.equal((await request('/')).darkMode, true);
    const draft = '/drafts/' + id;
    await put(draft, { code: 'abc', version: 0 });
    await put(draft, { code: 'stale', version: 0 }, 409);
    await put(draft, { code: 'fresh', version: 1 });
    await put(draft, { code: 'stale', version: 1 }, 409);
    assert.deepEqual(await request(draft), { code: 'fresh', version: 2 });
    assert.equal((await request(draft, { user: 72 })).code, null);

    const attempt = '/attempts/' + id;
    const body = { revision: 1, requestId: randomUUID(), mode: 'run', duration: 300, statuses: ['passed','passed'] };
    await post(attempt, body);
    assert.deepEqual((await request('/')).solved, []);
    await post(attempt, { ...body, mode: 'submit', requestId: randomUUID() }, 400);
    const submitted = { ...body, requestId: randomUUID(), mode: 'submit', statuses: Array(5).fill('passed') };
    await post(attempt, submitted);
    await post(attempt, submitted);
    await post(attempt, { ...body, requestId: randomUUID(), statuses: [], interruption: 'timeout' });
    const state = await request('/');
    assert.deepEqual(state.solved, [id]);
    assert.equal(state.lessons.length, 1);
    assert.equal(state.lessons[0].xp, 50);
    assert.deepEqual((await request('/', { user: 72 })).lessons, []);
    assert.deepEqual((await request('/', { user: 72 })).solved, []);
    assert.equal((await db.query('SELECT id FROM practice_attempts WHERE user_id=71')).rows.length, 3);
    assert.equal((await db.query('SELECT * FROM practice_case_results')).rows.length, 7);
    await post('/contact', { firstName: 'Ada', message: 'Test', email: 'bad' }, 400);
    await request('/contact', { user: 0, method: 'POST', body: { firstName: 'Ada', message: 'Test', email: 'a@example.test' } });
    const quizzes=await request('/quizzes');
    assert.equal(quizzes.length,22);
    const answers = { PostgreSQL: [1, 0, 2, 1, 0], MongoDB: [2, 0, 1, 1, 2] };
    for (const [course, choices] of Object.entries(answers)) {
      const quiz = quizzes.find(item => item.Course === course);
      const url = '/quizzes/' + quiz.id;
      const questions = await request(url);
      assert.equal(questions.length, 5);
      assert(questions.every(q => q.correct_index === undefined && q.explanation === undefined));
      const result = await post(url, { choices });
      assert.equal(result.score, 5);
      assert(result.review.every(item => item.explanation));
    }
    const quizPath='/quizzes/'+quizzes[0].id;
    const prompts=await request(quizPath);
    assert(prompts.length && prompts.every(q=>q.correct_index===undefined && q.explanation===undefined));
    await post(quizPath,{choices:[]},400);
    await post(quizPath,{choices:prompts.map(()=>9)},400);
    const graded=await post(quizPath,{choices:prompts.map(()=>0)});
    assert.equal(graded.review.length,prompts.length);
    const retake=await post(quizPath,{choices:graded.review.map(item=>item.correct)});
    assert.equal(retake.score,prompts.length);
    assert.equal(Number((await request('/quizzes',{user:72}))[0]['Completed attempts']),0);
    await post('/lessons/visit',lesson);
    await post('/lessons/visit',lesson);
    assert.equal((await db.query('SELECT * FROM lesson_visits')).rows.length,1);
    const guest = { lessons: ['java/first-java-program', 'missing/lesson'], jobs: ['job-01'], pins: ['dev-java'], solved: [id] };
    assert.equal((await post('/import', guest)).added, 2);
    assert.equal((await post('/import', guest)).added, 0);
    const bcrypt = require('bcryptjs');
    const current = randomUUID();
    const replacement = randomUUID();
    await db.query('UPDATE users SET password = $1 WHERE id = 71', [await bcrypt.hash(current, 4)]);
    await db.query("INSERT INTO user_tokens(user_id,refresh_token,expires_at) VALUES (71,'fixture',now())");
    await put('/password', { current: 'wrong', replacement }, 403);
    await put('/password', { current, replacement });
    assert.equal((await db.query('SELECT * FROM user_tokens WHERE user_id=71')).rows.length, 0);
    assert.ok(await bcrypt.compare(replacement, (await db.query('SELECT password FROM users WHERE id=71')).rows[0].password));
    await request('/', { expected: 401 });
    await signIn(71);
    const questionId = (await db.query('SELECT id FROM interview_questions WHERE cardinality(voice_points)>0 LIMIT 1')).rows[0].id;
    await post('/interviews', { answer: 'Example', questionId });
    assert.equal((await request('/interviews')).length, 1);
    assert.deepEqual(await request('/interviews', { user: 72 }), []);
    for (const page of ['users','content','analytics','contact','learning','lessons']) {
      await request('/admin/' + page, { expected: 403 });
      const report = await request('/admin/' + page, { user: 73 });
      assert.ok(report.length && !JSON.stringify(report).includes('password'));
    }
    console.log('Passed authenticated read/write, isolation, attempts, contact and admin API checks');
  } finally {
    server.close();
  }
}

module.exports = { checkLearning };

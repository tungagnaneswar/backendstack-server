const test = require('node:test');
const assert = require('node:assert/strict');
const { randomBytes } = require('node:crypto');
const express = require('express');
const jwt = require('jsonwebtoken');
const cookieParser = require('cookie-parser');

// Only storage handlers are stubbed. Requests use the actual routes and middleware.
process.env.JWT_SECRET = randomBytes(32).toString('hex');
const ok = (req, res) => res.sendStatus(204);
for (const [feature, names] of Object.entries({
  course: ['getCourses', 'getCourseById', 'createCourse', 'updateCourse', 'deleteCourse'],
  support: ['submitGiftCard', 'submitFeedback', 'getGiftCards', 'updateGiftCardStatus', 'getFeedback'],
})) {
  const path = require.resolve('../src/modules/' + feature + '/' + feature + '.controller.cjs');
  require.cache[path] = { exports: Object.fromEntries(names.map(name => [name, ok])) };
}
const app = express();
app.use(cookieParser());
app.get('/reports', require('../src/middlewares/auth.middleware.cjs'),
  require('../src/middlewares/admin.middleware.cjs'), ok);
app.use('/support', require('../src/modules/support/support.routes.cjs'));
app.use('/courses', require('../src/modules/course/course.routes.cjs'));

function session(role, type = 'access') {
  return jwt.sign({ id: 7, role, type }, process.env.JWT_SECRET, { expiresIn: '5m' });
}

test('public reads and submissions stay open, admin routes require an admin session', async t => {
  const server = app.listen(0, '127.0.0.1');
  t.after(() => server.close());
  await require('node:events').once(server, 'listening');
  const base = 'http://127.0.0.1:' + server.address().port;
  async function check(route, headers, expected) {
    const [method, path] = route.split(' ');
    const result = await fetch(base + path, { method, headers });
    assert.equal(result.status, expected, route + ' expected ' + expected);
    await result.text();
  }
  await check('GET /reports', { Cookie: 'accessToken=' + session('admin') }, 204);
  await check('GET /reports', { Cookie: 'accessToken=' + session('superadmin') }, 403);
  for (const route of ['GET /courses', 'GET /courses/1', 'POST /support/feedback', 'POST /support/gift-card']) {
    await check(route, {}, 204);
  }
  for (const route of ['GET /support/feedback', 'GET /support/gift-cards', 'PATCH /support/gift-cards/1',
    'POST /courses', 'PUT /courses/1', 'DELETE /courses/1']) {
    await check(route, {}, 401);
    await check(route, { Cookie: 'accessToken=' + session('student') }, 403);
    await check(route, { Cookie: 'accessToken=' + session('admin', 'refresh') }, 401);
    await check(route, { Cookie: 'accessToken=' + session('admin') }, 204);
    await check(route, { Authorization: 'Bearer ' + session('superadmin') }, 204);
  }
});

const test = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const { randomBytes } = require('node:crypto');
const express = require('express');
const cookieParser = require('cookie-parser');
const bcrypt = require('bcryptjs');

test('login cookies allow an admin request, refresh and logout', async t => {
  process.env.JWT_SECRET = randomBytes(32).toString('hex');
  process.env.JWT_REFRESH_SECRET = randomBytes(32).toString('hex');
  const password = randomBytes(20).toString('hex');
  const user = { id: 7, email: 'admin@example.test', name: 'Test', role: 'admin' };
  const hash = await bcrypt.hash(password, 4);
  const tokens = new Map();
  // Run the real auth service against an in-memory user and token store.
  require.cache[require.resolve('../src/config/prisma.cjs')] = { exports: {
    users: {
      async findUnique({ where }) {
        if (where.id === user.id) return user;
        if (where.email === user.email) return { ...user, password: hash };
        return null;
      },
    },
    user_tokens: {
      async create({ data }) { tokens.set(data.refresh_token, data); },
      async findUnique({ where }) { return tokens.get(where.refresh_token); },
      async delete({ where }) { tokens.delete(where.refresh_token); },
      async deleteMany() {},
    },
  } };
  const app = express();
  app.use(express.json(), cookieParser());
  app.use('/auth', require('../src/modules/auth/auth.routes.cjs'));
  app.get('/admin', require('../src/middlewares/auth.middleware.cjs'),
    require('../src/middlewares/admin.middleware.cjs').requireAdmin, (req, res) => res.sendStatus(204));
  const server = app.listen(0, '127.0.0.1');
  t.after(() => server.close());
  await once(server, 'listening');
  const base = 'http://127.0.0.1:' + server.address().port;
  const login = await fetch(base + '/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: user.email, password }),
  });
  assert.equal(login.status, 200);
  assert.deepEqual((await login.json()).data.user, user);
  function sessionHeaders(response) {
    const cookies = response.headers.getSetCookie();
    for (const name of ['accessToken', 'refreshToken']) {
      assert.ok(cookies.some(c => c.startsWith(name + '=') && c.includes('HttpOnly')));
    }
    return { Cookie: cookies.map(c => c.split(';')[0]).join('; ') };
  }
  const headers = sessionHeaders(login);
  assert.equal((await fetch(base + '/admin', { headers })).status, 204);
  const refresh = await fetch(base + '/auth/refresh', { method: 'POST', headers });
  assert.equal(refresh.status, 200);
  const refreshed = sessionHeaders(refresh);
  const me = await fetch(base + '/auth/me', { headers: refreshed });
  assert.deepEqual((await me.json()).data, user);
  assert.equal(tokens.size, 1);
  const logout = await fetch(base + '/auth/logout', { method: 'POST', headers: refreshed });
  assert.equal(logout.status, 200);
  assert.equal(tokens.size, 0);
  assert.ok(logout.headers.getSetCookie().some(cookie => cookie.startsWith('accessToken=;')));
});

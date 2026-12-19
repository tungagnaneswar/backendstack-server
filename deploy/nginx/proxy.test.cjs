'use strict';

// Standalone integration test. No database, credentials or running app required.
const test = require('node:test');
const assert = require('node:assert/strict');
const { execFileSync, spawn } = require('node:child_process');
const { once } = require('node:events');
const fs = require('node:fs');
const http = require('node:http');
const http2 = require('node:http2');
const https = require('node:https');
const os = require('node:os');
const path = require('node:path');
const { setTimeout: sleep } = require('node:timers/promises');
const express = require('express');
const { configureProxy } = require('../../src/config/proxy.cjs');

const nginx = process.env.NGINX_BIN || 'nginx';
const openssl = process.env.OPENSSL_BIN || 'openssl';
const host = 'backendstack.example';
const local = '127.0.0.1';

async function listen(server) {
  server.listen(0, local);
  await once(server, 'listening');
  return server.address().port;
}

async function upstream(t, name) {
  const app = express();
  configureProxy(app, 'true');
  app.use(express.text({ type: '*/*', limit: '1mb' }));
  app.use((req, res) => {
    if (req.url === '/dashboard') return res.redirect('http://127.0.0.1:3000/login');
    if (req.url === '/api/busy') return res.status(429).set('Retry-After', '90').send('busy');
    res.cookie('accessToken', 'test', { sameSite: 'none' });
    res.json({ name, url: req.url, method: req.method, ip: req.ip, secure: req.secure,
      headers: req.headers, body: req.body });
  });
  const server = http.createServer(app);
  t.after(() => server.close());
  return listen(server);
}

function request(port, ca, url, { method = 'GET', headers = {}, body = '' } = {}) {
  return new Promise((resolve, reject) => {
    const transport = ca ? https : http;
    const req = transport.request({
      hostname: local, port, path: url, method, ca, servername: host,
      headers: { host, ...headers }, timeout: 5000,
    }, res => {
      let text = '';
      res.setEncoding('utf8');
      res.on('data', chunk => { text += chunk; });
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, text }));
    });
    req.on('timeout', () => req.destroy(new Error('Proxy timed out')));
    req.on('error', reject);
    req.end(body);
  });
}

test('production proxy config with isolated HTTPS and two local upstreams', async t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'backendstack-nginx-'));
  const options = { cwd: dir, windowsHide: true };
  const args = ['-p', dir.replaceAll('\\', '/') + '/', '-c', 'nginx.conf'];
  let child;
  t.after(async () => {
    if (child?.exitCode === null) {
      const stopped = once(child, 'exit');
      execFileSync(nginx, [...args, '-s', 'quit'], options);
      await stopped;
    }
    const log = path.join(dir, 'logs/error.log');
    if (!t.passed && fs.existsSync(log)) t.diagnostic(fs.readFileSync(log, 'utf8').slice(-1200));
    fs.rmSync(dir, { recursive: true, force: true });
  });
  fs.mkdirSync(path.join(dir, 'logs'));
  fs.mkdirSync(path.join(dir, 'temp'));
  execFileSync(openssl, ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
    '-subj', '/CN=' + host, '-addext', 'subjectAltName=DNS:' + host,
    '-keyout', 'privkey.pem', '-out', 'fullchain.pem'], { ...options, stdio: 'pipe' });
  const ca = fs.readFileSync(path.join(dir, 'fullchain.pem'));
  const web = await upstream(t, 'web');
  const api = await upstream(t, 'api');
  const plain = http.createServer();
  const tls = http.createServer();
  const httpPort = await listen(plain);
  const httpsPort = await listen(tls);
  plain.close();
  tls.close();

  // Change only listeners, upstream addresses, certificate paths and log paths.
  const site = fs.readFileSync(path.join(__dirname, 'backendstack.conf'), 'utf8')
    .replaceAll('listen 80', 'listen ' + local + ':' + httpPort)
    .replaceAll('listen 443', 'listen ' + local + ':' + httpsPort)
    .replace('server 127.0.0.1:3000;', 'server ' + local + ':' + web + ';')
    .replace('server 127.0.0.1:5000;', 'server ' + local + ':' + api + ';')
    .replaceAll('/etc/letsencrypt/live/' + host + '/', '')
    .replace('/var/log/nginx/', 'logs/');
  fs.writeFileSync(path.join(dir, 'nginx.conf'), 'daemon off;\nerror_log logs/error.log notice;\nevents {}\nhttp {\n' + site + '\n}\n');
  execFileSync(nginx, [...args, '-t'], options);
  child = spawn(nginx, args, options);
  const get = (url, opts) => request(httpsPort, ca, url, opts);
  for (let i = 0; i < 100; i++) {
    try {
      await get('/');
      break;
    } catch (err) {
      if (err.code !== 'ECONNREFUSED' || i === 99) throw err;
      await sleep(50);
    }
  }

  const redirect = await request(httpPort, null, '/courses?q=test');
  assert.equal(redirect.status, 308);
  assert.equal(redirect.headers.location, 'https://' + host + '/courses?q=test');
  assert.equal((await request(httpPort, null, '/', { headers: { host: 'wrong.example' } })).status, 421);
  assert.equal((await get('/dashboard')).headers.location, 'https://' + host + '/login');
  for (const url of ['/courses', '/_next/static/chunk.js', '/apiary']) {
    assert.equal(JSON.parse((await get(url)).text).name, 'web');
  }

  const url = '/api/payments/webhook?q=private-query';
  const body = '{ "event": "test" }\n';
  const result = await get(url, { method: 'POST', body, headers: {
    'content-type': 'application/json', 'x-razorpay-signature': 'test-signature',
    'x-forwarded-for': '192.0.2.1', 'x-forwarded-host': 'wrong.example',
    'x-forwarded-proto': 'http', forwarded: 'for=192.0.2.1', cookie: 'session=test',
  } });
  const echo = JSON.parse(result.text);
  assert.equal(echo.name, 'api');
  assert.equal(echo.url, url);
  assert.equal(echo.body, body);
  assert.equal(echo.ip, local);
  assert.equal(echo.secure, true);
  assert.equal(echo.headers['x-forwarded-host'], host);
  assert.equal(echo.headers.forwarded, undefined);
  assert.equal(echo.headers['x-razorpay-signature'], 'test-signature');
  assert.equal(echo.headers.cookie, 'session=test');
  assert.equal(result.headers['x-powered-by'], undefined);
  for (const flag of [/Secure/i, /HttpOnly/i, /SameSite=Lax/i]) {
    assert.match(result.headers['set-cookie'][0], flag);
  }
  assert.equal((await get('/api/upload', { method: 'POST', body: 'x'.repeat(102401) })).status, 413);
  const busy = await get('/api/busy');
  assert.equal(busy.headers['retry-after'], '90');
  assert.equal(busy.text, 'busy');

  // An empty bucket should accept its burst and then reject sustained excess.
  for (const [routes, burst] of [
    [['auth/login', 'auth/register', 'learning/password'], 5],
    [['support/feedback', 'support/gift-card', 'learning/contact'], 3],
    [['interview/generate-questions', 'resume/suggest'], 5],
    [['payments/orders', 'payments/verify'], 5],
    [['auth/refresh'], 10],
  ]) {
    for (let i = 0; i <= burst + 1; i++) {
      const route = routes[i % routes.length];
      const response = await get('/api/' + route + (i % 2 ? '/?test=1' : ''), {
        method: route === 'learning/password' ? 'PUT' : 'POST',
        headers: { 'x-forwarded-for': '192.0.2.' + i },
      });
      if (i < burst) assert.equal(response.status, 200, route + ' request ' + (i + 1));
      if (i === burst + 1) assert.equal(response.status, 429, route);
      if (response.status === 429) {
        assert.equal(response.headers['retry-after'], '12');
        assert.equal(response.headers['x-content-type-options'], 'nosniff');
        assert.equal(JSON.parse(response.text).success, false);
      } else {
        assert.equal(response.status, 200);
      }
    }
  }
  assert.equal((await get('/api/auth/me')).status, 200);
  // Send more than the API burst of 40, below the separate concurrency cap of 60.
  // Multiplex on one TLS session so handshake time cannot refill the bucket.
  const session = http2.connect('https://' + local + ':' + httpsPort, { ca, servername: host });
  try {
    await once(session, 'connect');
    const statuses = await Promise.all(Array.from({ length: 55 }, async () => {
      const stream = session.request({ ':authority': host, ':path': '/api/catalog/courses' });
      stream.resume();
      const [headers] = await once(stream, 'response');
      return headers[':status'];
    }));
    assert.ok(statuses.includes(429), 'General API traffic has a limit too');
    assert.ok(statuses.every(status => status === 200 || status === 429));
  } finally {
    session.close();
  }
  assert.equal((await get('/courses')).status, 200);
  assert.equal((await get('/_next/static/chunk.js')).status, 200);
  await sleep(2300); // Refresh allows 30 requests per minute, restoring one slot every two seconds.
  assert.equal((await get('/api/auth/refresh', { method: 'POST' })).status, 200);
  assert.doesNotMatch(fs.readFileSync(path.join(dir, 'logs/backendstack.access.log'), 'utf8'), /private-query|session=test/);
});

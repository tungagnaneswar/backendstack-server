'use strict';

Object.assign(process.env, {
  DB_HOST:'127.0.0.1', DB_PORT:'5432', DB_NAME:'test', DB_USER:'test', DB_PASSWORD:'test',
});

const test = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const express = require('express');
const { createRateLimiter } = require('../src/utils/rateLimit.cjs');
const { generateJsonText } = require('../src/utils/gemini.cjs');
const interviewController = require('../src/modules/interview/interview.controller.cjs');
const resumeRouter = require('../src/modules/resume/suggestRoute.cjs');
const supportController = require('../src/modules/support/support.controller.cjs');
const courseController = require('../src/modules/course/course.controller.cjs');

async function startApp(t, setup) {
  const app = express();
  app.use(express.json());
  setup(app);
  const server = app.listen(0, '127.0.0.1');
  t.after(() => server.close());
  await once(server, 'listening');
  return 'http://127.0.0.1:' + server.address().port;
}

test('rate limiter enforces window cap per key', () => {
  const limited = createRateLimiter({ windowMs: 60000, max: 2 });
  assert.equal(limited('127.0.0.1'), false);
  assert.equal(limited('127.0.0.1'), false);
  assert.equal(limited('127.0.0.1'), true);
  assert.equal(limited('127.0.0.2'), false);
});

test('Gemini client sends API key via header and never in query string', async t => {
  const originalFetch = global.fetch;
  t.after(() => { global.fetch = originalFetch; });

  let capturedUrl = '';
  let capturedHeaders = {};
  global.fetch = async (url, options) => {
    capturedUrl = String(url);
    capturedHeaders = options.headers;
    return {
      ok: true,
      json: async () => ({ candidates: [{ content: { parts: [{ text: '["ok"]' }] } }] }),
    };
  };

  const text = await generateJsonText('test prompt', { apiKey: 'secret-test-key' });
  assert.equal(text, '["ok"]');
  assert.equal(capturedUrl.includes('secret-test-key'), false);
  assert.equal(new URL(capturedUrl).search, '');
  assert.equal(capturedHeaders['x-goog-api-key'], 'secret-test-key');
});

test('AI endpoints validate payloads and enforce rate limits', async t => {
  process.env.GEMINI_API_KEY = 'dummy-key';
  const originalFetch = global.fetch;
  t.after(() => {
    global.fetch = originalFetch;
    delete process.env.GEMINI_API_KEY;
  });

  global.fetch = async (url, options) => {
    if (String(url).startsWith('https://generativelanguage.googleapis.com/')) {
      return {
        ok: true,
        json: async () => ({ candidates: [{ content: { parts: [{ text: '["suggestion"]' }] } }] }),
      };
    }
    return originalFetch(url, options);
  };

  const base = await startApp(t, app => {
    app.post('/interview/evaluate', interviewController.evaluateAnswer);
    app.use('/resume', resumeRouter);
  });

  const badAnswer = await fetch(base + '/interview/evaluate', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question: 'q', answer: 'a'.repeat(12001) }),
  });
  assert.equal(badAnswer.status, 400);

  const nonArraySkills = await fetch(base + '/resume/suggest', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ type: 'summary', skills: 12345 }),
  });
  assert.equal(nonArraySkills.status, 200);
  assert.deepEqual((await nonArraySkills.json()).suggestions, ['suggestion']);

  let resume429 = 0;
  for (let i = 0; i < 21; i++) {
    const res = await fetch(base + '/resume/suggest', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ type: 'summary' }),
    });
    if (res.status === 429) resume429++;
  }
  assert.ok(resume429 >= 1);
});

test('support and course endpoints reject malformed IDs, bounds, and unsafe URLs', async t => {
  const base = await startApp(t, app => {
    app.post('/support/gift-card', supportController.submitGiftCard);
    app.patch('/support/gift-cards/:id', supportController.updateGiftCardStatus);
    app.post('/support/feedback', supportController.submitFeedback);
    app.get('/courses/:id', courseController.getCourseById);
    app.post('/courses', courseController.createCourse);
  });

  const badUuid = await fetch(base + '/support/gift-cards/not-a-uuid', {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ status: 'redeemed' }),
  });
  assert.equal(badUuid.status, 400);

  const badAmount = await fetch(base + '/support/gift-card', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code: 'ABCD1234', amount: -50 }),
  });
  assert.equal(badAmount.status, 400);

  const longFeedback = await fetch(base + '/support/feedback', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ feedback: 'x'.repeat(2001) }),
  });
  assert.equal(longFeedback.status, 400);

  const badCourseId = await fetch(base + '/courses/not-a-uuid');
  assert.equal(badCourseId.status, 400);

  const badThumbnail = await fetch(base + '/courses', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ title: 'Java', thumbnail_url: 'javascript:alert(1)' }),
  });
  assert.equal(badThumbnail.status, 400);
});

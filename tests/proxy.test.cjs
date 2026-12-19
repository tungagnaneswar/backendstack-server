'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const express = require('express');
const { configureProxy } = require('../src/config/proxy.cjs');

test('standalone Express ignores forwarded IP addresses', () => {
  const app = express();
  assert.equal(configureProxy(app), undefined);
  assert.equal(app.get('trust proxy'), false);
  assert.throws(() => configureProxy(app, 'yes'), /BEHIND_NGINX/);
});

test('NGINX mode binds to the local proxy and trusts exactly one hop', () => {
  const app = express();
  assert.equal(configureProxy(app, 'true'), '127.0.0.1');
  const trust = app.get('trust proxy fn');
  assert.equal(trust('127.0.0.1', 0), true);
  assert.equal(trust('127.0.0.1', 1), false);
  assert.equal(trust('192.0.2.1', 0), false);
});

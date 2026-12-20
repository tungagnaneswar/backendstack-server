'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { randomBytes, createHmac } = require('node:crypto');
const express = require('express');
const { once } = require('node:events');

test('webhook processing requires a configured secret and a valid raw-body signature',async t => {
  const key = require.resolve('../src/modules/payment/payment.service.cjs');
  let calls = 0;
  require.cache[key] = { exports: { async handleWebhook() { calls++; return {handled:true}; } } };
  const app = express();
  app.use(express.json({verify(req,res,body) { req.rawBody = body; }}));
  app.post('/',require('../src/modules/payment/payment.controller.cjs').webhook);
  const server = app.listen(0,'127.0.0.1');
  await once(server,'listening');
  t.after(() => server.close());
  const body = '{ "event": "payment.captured", "payload": {} }';
  const request = signature => fetch('http://127.0.0.1:'+server.address().port,{
    method:'POST', headers:{'Content-Type':'application/json','x-razorpay-signature':signature}, body,
  });
  delete process.env.RAZORPAY_WEBHOOK_SECRET;
  assert.equal((await request('')).status,503);
  const secret = process.env.RAZORPAY_WEBHOOK_SECRET = randomBytes(32).toString('hex');
  assert.equal((await request('wrong')).status,400);
  assert.equal((await request('0'.repeat(64))).status,400);
  assert.equal(calls,0);
  const signature = createHmac('sha256',secret).update(body).digest('hex');
  assert.equal((await request(signature)).status,200);
  assert.equal(calls,1);
});

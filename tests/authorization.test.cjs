'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { randomUUID } = require('node:crypto');
const express = require('express');
const jwt = require('jsonwebtoken');
const { fixture } = require('./security-db.cjs');
const { runSession, scopedQuery } = require('../src/config/session.cjs');

test('only superadmins manage access, revocation is immediate, private records stay isolated', async t => {
  process.env.JWT_SECRET = randomUUID();
  const { pool, db } = await fixture(t);
  await db.exec(`
    INSERT INTO users(id,email,password,role,permissions) VALUES
      (1,'learner@example.test','fixture','user','{}'),
      (2,'teacher@example.test','fixture','admin','{content}'),
      (3,'owner@example.test','fixture','superadmin','{}');
    INSERT INTO user_profile(user_id) VALUES(1),(2);
  `);
  const sid = {};
  async function login(id) {
    sid[id] = randomUUID();
    await db.query("INSERT INTO user_tokens(id,user_id,refresh_token,expires_at) VALUES ($1,$2,$3,now()+interval '1 day')",
      [sid[id],id,randomUUID()]);
  }
  for (const id of [1,2,3]) await login(id);
  const as = (id,sql) => runSession(sid[id], () => scopedQuery(pool,sql));
  assert.deepEqual((await as(1,'SELECT user_id FROM user_profile')).rows, [{ user_id: 1 }]);
  assert.equal((await pool.query('SELECT * FROM user_profile')).rows.length, 0);
  assert.equal((await as(1,"UPDATE user_profile SET bio='invalid' WHERE user_id=2")).rowCount,0);
  await assert.rejects(as(1,"UPDATE users SET role='superadmin' WHERE id=1"), { code: '42501' });
  await assert.rejects(as(2,"SELECT bs.set_access(1,0,'admin','{}',false)"), { code: '42501' });
  await assert.rejects(db.query("UPDATE users SET role='instructor' WHERE id=1"), { code: '23514' });
  await assert.rejects(as(3,'DELETE FROM admin_audit_log'), { code: '42501' });
  await pool.query("INSERT INTO support_feedback(feedback) VALUES ('private')");
  assert.equal((await as(2,'SELECT * FROM support_feedback')).rowCount,0);
  assert.equal((await as(3,'SELECT * FROM support_feedback')).rowCount,1);

  const app = express();
  app.use(express.json());
  const auth = require('../src/middlewares/auth.middleware.cjs');
  const { requirePermission } = require('../src/middlewares/admin.middleware.cjs');
  app.get('/reports',auth,requirePermission('billing'),(req,res)=>res.sendStatus(204));
  for (const [feature,names] of Object.entries({
    course: ['getCourses','getCourseById','createCourse','updateCourse','deleteCourse'],
    support: ['submitGiftCard','submitFeedback','getGiftCards','updateGiftCardStatus','getFeedback'],
  })) {
    const file = require.resolve('../src/modules/'+feature+'/'+feature+'.controller.cjs');
    require.cache[file] = { exports: Object.fromEntries(names.map(name => [name,(req,res)=>res.sendStatus(204)])) };
    app.use('/'+feature, require('../src/modules/'+feature+'/'+feature+'.routes.cjs'));
  }
  app.use(require('../src/modules/learning/learning.routes.cjs').routes(pool));
  const server = app.listen(0,'127.0.0.1');
  await require('node:events').once(server,'listening');
  t.after(() => server.close());
  async function check(id,route,status,body,type='access') {
    const [method,path] = route.split(' ');
    // Forged role claims must be ignored even with a valid signature.
    const token = jwt.sign({id,sid:sid[id],type,role:'superadmin'},process.env.JWT_SECRET,{expiresIn:'5m'});
    const res = await fetch('http://127.0.0.1:'+server.address().port+path,{
      method,body:JSON.stringify(body),headers:{'X-Account-Id':String(id),'Content-Type':'application/json',
        Authorization:id ? 'Bearer '+token : ''},
    });
    assert.equal(res.status,status,route+' '+await res.text());
  }
  await check(0,'GET /course',204);
  await check(0,'POST /support/feedback',204);
  for (const route of ['POST /course','PUT /course/1','DELETE /course/1']) {
    await check(0,route,401);
    await check(1,route,403);
    await check(2,route,401,undefined,'refresh');
    await check(2,route,204);
    await check(3,route,204);
  }
  for (const route of ['GET /support/feedback','GET /support/gift-cards','PATCH /support/gift-cards/1','GET /reports']) {
    await check(1,route,403);
    await check(2,route,403);
    await check(3,route,204);
  }
  const change = { role:'admin', permissions:['billing'], suspended:false, version:0 };
  await check(2,'GET /admin/access',403);
  await check(3,'GET /admin/access',200);
  await check(2,'PUT /admin/access/1',403,change);
  await check(3,'PUT /admin/access/3',400,change);
  await check(3,'PUT /admin/access/1',400,{ ...change,role:'superadmin' });
  await check(3,'PUT /admin/access/1',400,{ ...change,permissions:['access'] });
  await check(3,'PUT /admin/access/2',200,change);
  await check(3,'PUT /admin/access/2',409,change);
  await check(2,'POST /course',401);
  await login(2);
  await check(2,'GET /reports',204);
  await check(2,'POST /course',403);
  await check(3,'PUT /admin/access/2',200,{ ...change,version:1,suspended:true });
  await check(2,'GET /reports',401);
  assert.equal((await as(3,'SELECT * FROM admin_audit_log')).rowCount,2);
  assert.equal((await as(1,'SELECT * FROM admin_audit_log')).rowCount,0);
});

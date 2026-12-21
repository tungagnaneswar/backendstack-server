'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { randomUUID } = require('node:crypto');
const express = require('express');
const jwt = require('jsonwebtoken');
const { fixture } = require('./security-db.cjs');
const { install } = require('../prisma/design/resources-install.cjs');
const { runSession, scopedQuery } = require('../src/config/session.cjs');
const { catalog } = require('../src/modules/catalog/catalog.cjs');

test('content editors can publish resources, neither role can permanently delete them', async t => {
  process.env.JWT_SECRET = randomUUID();
  const { pool, db } = await fixture(t);
  await db.transaction(async tx => {
    assert.equal(await install(tx), true);
    assert.equal(await install(tx), false);
  });
  await db.exec(`INSERT INTO users(id,email,password,role,permissions) VALUES
    (1,'reader@example.test','fixture','user','{}'),
    (2,'editor@example.test','fixture','admin','{content}'),
    (3,'owner@example.test','fixture','superadmin','{}'),
    (4,'other@example.test','fixture','admin','{users}')`);
  const sessions = {};
  for (const id of [1,2,3,4]) {
    sessions[id] = randomUUID();
    await db.query("INSERT INTO user_tokens(id,user_id,refresh_token,expires_at) VALUES ($1,$2,$3,now()+interval '1 day')",
      [sessions[id],id,randomUUID()]);
  }
  const app = express();
  app.use(express.json());
  app.use(require('../src/modules/learning/learning.routes.cjs').routes(pool));
  const server = app.listen(0, '127.0.0.1');
  await require('node:events').once(server, 'listening');
  t.after(() => server.close());
  const origin = 'http://127.0.0.1:' + server.address().port + '/admin/';
  const base = origin + 'resources';
  async function request(id, method, status, body, key = '', url = base) {
    const token = jwt.sign({ id, sid:sessions[id], type:'access' }, process.env.JWT_SECRET, { expiresIn:'5m' });
    const res = await fetch(url + (key ? '/' + key : ''), {
      method, body:JSON.stringify(body), headers:{ 'X-Account-Id':String(id),
        'Content-Type':'application/json', Authorization:'Bearer ' + token },
    });
    const result = await res.json();
    assert.equal(res.status, status, JSON.stringify(result));
    return result.data;
  }
  const draft = { title:' Java examples ', url:'https://example.org', category:'Java & Backend',
    description:'Short examples', tags:['Java','Java'], pricing:'Free', position:10, published:false };
  for (const id of [1,4]) {
    await request(id,'GET',403);
    await request(id,'POST',403,draft);
  }
  for (const bad of [{ url:'javascript:alert(1)' }, { category:'Other' }, { position:0 }, { published:'false' }]) {
    await request(2,'POST',400,{ ...draft, ...bad });
  }
  const created = await request(2,'POST',200,draft);
  assert.deepEqual(created.tags,['Java']);
  assert.equal(created.title,'Java examples');
  assert.deepEqual((await request(3,'GET',200)).items,[created]);
  assert.deepEqual(await catalog(pool).resources(),[]);
  assert.deepEqual((await pool.query('SELECT id FROM resources')).rows,[]);
  const published = await request(2,'PUT',200,{ ...created, published:true },created.id);
  assert.equal((await catalog(pool).resources())[0].id,created.id);
  await request(3,'PUT',409,created,created.id);
  await request(4,'DELETE',403,published,created.id);
  const as = (id,sql) => runSession(sessions[id], () => scopedQuery(pool,sql));
  await assert.rejects(as(2,'DELETE FROM resources'), { code:'42501' });
  await assert.rejects(as(3,'DELETE FROM resources'), { code:'42501' });
  await as(4,'UPDATE resources SET is_published=false');
  assert.equal((await catalog(pool).resources()).length,1);
  const hidden = await request(3,'PUT',200,{ ...published, published:false },created.id);
  assert.deepEqual(await catalog(pool).resources(),[]);
  await request(3,'DELETE',200,hidden,created.id);
  assert.deepEqual((await request(2,'GET',200)).items,[]);
  assert.equal((await db.query("SELECT id FROM admin_audit_log WHERE target_type='resources'")).rows.length,4);
  assert.equal((await db.query('SELECT count(*)::int n FROM resources WHERE deleted_at IS NOT NULL')).rows[0].n,1);
  await db.exec("INSERT INTO practice_tracks(slug,label,position) VALUES ('java','Java',1)");
  const example = { input:'2',output:'4',explanation:'Double' };
  const samples = {
    courses:{title:'Java',slug:'java',level:'beginner',position:1,price:0},
    lessons:{title:'Types',slug:'types',description:'Intro',category:'Java',author:'Editor',read_time:'5 min',position:1,
      sections:[{title:'Start',content:'Hello'}]},
    quizzes:{title:'Basics',questions:[{prompt:'Choose',options:['A','B'],answer:2}]},
    interviews:{category:'Java',question:'Why?',answer:'Because',position:1},
    resources:draft,
    jobs:{title:'Developer',company:'Team',location:'Remote',type:'Full-time',experience:'1 year',source:'LinkedIn',
      source_url:'https://example.org/',description:'Description',featured:false,verified:true},
    articles:{title:'Guide',slug:'guide',excerpt:'Intro',author_name:'User',author_role:'Editor',read_time:'2 min',
      position:1,sections:[{type:'paragraphs',text:'Intro'}]},
    problems:{title:'Double',track_slug:'java',difficulty:'Easy',kind:'java',company:'Example',
      company_url:'https://example.org/',resource_url:'/courses/java/types',topics:['Java'],position:1,task:'Double',
      description:'Double',examples:[example,example],constraints:['Positive'],hints:['Add','Twice'],starter:'int x;',
      solution:'x+x',reference_code:'return x+x;',cases:[{name:'First',input:'1',expected:'2'},{name:'Second',input:'2',expected:'4'}]},
  };
  const tables = { problems:'practice_problems', interviews:'interview_questions' };
  const api = catalog(pool);
  const publicReads = { courses:api.courses, lessons:async()=> (await api.courses())[0]?.lessons || [],
    problems:api.practice, articles:api.articles, resources:api.resources, jobs:api.jobs,
    interviews:async()=>Object.keys(await api.questions()),quizzes:async()=>(await pool.query('SELECT id FROM quizzes')).rows };
  const content = origin + 'content';
  for (const [name,sample] of Object.entries(samples)) {
    const route = content + '/' + name;
    const call = (id,method,status,body,key) => request(id,method,status,body,key,route);
    await db.query('UPDATE users SET permissions=$1 WHERE id=4',[[name]]);
    assert.equal((await request(4,'GET',200,undefined,'',content)).length,1);
    await request(4,'GET',403,undefined,'',content + (name==='jobs'?'/courses':'/jobs'));
    await call(1,'GET',403);
    await call(1,'POST',403,sample);
    const fields = (await call(4,'GET',200)).fields;
    assert(fields.length);
    if (name === 'quizzes') {
      await call(4,'POST',400,{...sample,questions:[{...sample.questions[0],answer:5}],published:true});
      assert.equal((await call(4,'GET',200)).items.length,0);
    }
    const item = await call(4,'POST',200,{...sample,published:false});
    const key = item.id || item.slug;
    assert.equal((await publicReads[name]()).length,0,name);
    const loaded = await call(4,'GET',200,undefined,key);
    if (name === 'courses') {
      samples.lessons.course_id = key;
      samples.quizzes.course_id = key;
    }
    if (name === 'courses') loaded.price = Number(loaded.price);
    const updated = await call(4,'PUT',200,{...loaded,published:true},key);
    assert.equal((await publicReads[name]()).length,1,name);
    if (name==='resources') await db.query('INSERT INTO pinned_resources(resource_id,user_id) VALUES ($1,1)',[key]);
    if (name==='problems') assert.equal((await api.problem('java',key)).exercise.tests.length,2);
    const trashed = await call(4,'DELETE',200,updated,key);
    assert.equal((await publicReads[name]()).length,0,name);
    await call(3,'PUT',409,{...updated,version:trashed.version,published:true},key);
    await call(3,'POST',409,updated,key+'/restore');
    const restored = await call(3,'POST',200,trashed,key+'/restore');
    assert.equal(restored.id,key);
    assert.equal((await publicReads[name]()).length,0,name);
    await assert.rejects(as(3,'DELETE FROM '+(tables[name] || name)),{ code:'42501' });
    if (name==='courses') await call(3,'PUT',200,{...loaded,published:true,version:restored.version},key);
    if (name==='resources') assert.equal((await db.query('SELECT * FROM pinned_resources')).rows.length,1);
  }
  assert.equal((await db.query("SELECT * FROM admin_audit_log WHERE action='restore'")).rows.length,8);
});

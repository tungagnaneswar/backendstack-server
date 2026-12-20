'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { randomBytes } = require('node:crypto');
const path = require('node:path');
const { options, verifyRuntime } = require('../src/config/postgres.cjs');
const { migrate } = require('../prisma/design/access-install.cjs');

test('connection string parameters cannot disable server verification', () => {
  const settings = options('postgres://localhost/test?sslmode=no-verify&ssl=false&options=unsafe',
    { DATABASE_CA_PEM:'test\\nca' });
  assert.deepEqual(settings.ssl,{rejectUnauthorized:true, ca:'test\nca'});
  assert.equal(new URL(settings.connectionString).search,'');
});

test('migration validates separate logins, promotes only the target, and rolls back cleanly',async t => {
  const { PGlite } = require('@electric-sql/pglite');
  const db = new PGlite();
  t.after(() => db.close());
  for (const file of ['00-empty-only','01-modules']) {
    await db.exec(readFileSync(path.resolve(__dirname,'../prisma/design/'+file+'.sql'),'utf8'));
  }
  await db.exec(`INSERT INTO users(email,password) VALUES ('target@example.test','hash'),('other@example.test','hash');
    BEGIN`);
  const connection = {query: (sql,args) => sql.includes('CREATE SCHEMA bs') ? db.exec(sql) : db.query(sql,args)};
  const secret = () => randomBytes(48).toString('hex');
  await migrate(connection,secret(),secret(),'target@example.test');
  assert.deepEqual((await db.query('SELECT role FROM users ORDER BY id')).rows,
    [{role:'superadmin'},{role:'user'}]);
  await assert.rejects(verifyRuntime(db),{code:'UNSAFE_RUNTIME'});
  await db.exec('SET LOCAL ROLE backendstack_runtime');
  assert.equal((await db.query("SELECT has_function_privilege(current_user,'bs.lookup(text)','EXECUTE') AS allowed")).rows[0].allowed,false);
  await db.exec('ROLLBACK');
  assert.equal((await db.query("SELECT 1 FROM users WHERE role='superadmin'")).rowCount,0);
});

'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { randomBytes } = require('node:crypto');
const path = require('node:path');
const { options, verifyRuntime } = require('../src/config/postgres.cjs');
const { migrate } = require('../prisma/design/access-install.cjs');

const settings = {
  DB_HOST:'localhost', DB_PORT:'5433', DB_NAME:'app', DATABASE_CA_PEM:'test\\nca',
  DB_USER:'app_user', DB_PASSWORD:'a@b:#%? /+',
  AUTH_DB_USER:'auth_user', AUTH_DB_PASSWORD:'auth-test',
  MIGRATION_DB_USER:'owner', MIGRATION_DB_PASSWORD:'migration-test',
};

test('each pool uses separate credentials, plain password characters and verified TLS', () => {
  for (const [role,prefix] of [['runtime','DB'],['auth','AUTH_DB'],['migration','MIGRATION_DB']]) {
    const config = options(role, settings);
    assert.deepEqual(config,{
      host:'localhost', port:5433, database:'app', user:settings[prefix+'_USER'], password:settings[prefix+'_PASSWORD'],
      ssl:{rejectUnauthorized:true, ca:'test\nca'}, connectionTimeoutMillis:10000,
    });
  }
});

test('missing credentials and invalid database targets fail before connecting', () => {
  assert.throws(() => options('auth',{...settings,AUTH_DB_PASSWORD:''}),/AUTH_DB_PASSWORD/);
  assert.throws(() => options('migration',{...settings,MIGRATION_DB_USER:undefined}),/MIGRATION_DB_USER/);
  assert.throws(() => options('runtime',{...settings,DB_HOST:'user@host/db'}),/DB_HOST/);
  for (const port of ['0','65536','abc','5432.5','']) {
    assert.throws(() => options('runtime',{...settings,DB_PORT:port}),/DB_PORT/);
  }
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

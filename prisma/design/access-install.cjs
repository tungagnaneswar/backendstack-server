'use strict';
// Local cutover for an existing installation. Dry-run by default.
// Use the provider's CA. Never accept a certificate obtained from the socket.
const fs = require('node:fs');
const { randomBytes } = require('node:crypto');
const dotenv = require('dotenv');
const { databasePool, verifyRuntime, verifyAuth } = require('../../src/config/postgres.cjs');
const secret = () => randomBytes(48).toString('hex');
const apply = process.argv.includes('--apply');
const target = process.env.BOOTSTRAP_EMAIL?.trim().toLowerCase();
const key = 'backendstack-05-access';
const staged = '.env.runtime.local';

async function migrate(db, password, authPassword, targetEmail) {
  await db.query("SET LOCAL lock_timeout='5s'");
  await db.query("SET LOCAL statement_timeout='30s'");
  await db.query('SELECT pg_advisory_xact_lock(hashtext($1))',[key]);
  const installed = await db.query('SELECT 1 FROM public._migrations WHERE filename=$1',[key]);
  if (installed.rowCount) throw new Error('ALREADY_INSTALLED');
  const account = await db.query('SELECT id FROM public.users WHERE lower(email)=$1 FOR UPDATE',[targetEmail]);
  if (account.rowCount !== 1) throw new Error('EXPECTED_ONE_EXISTING_ACCOUNT');
  const id = account.rows[0].id;
  await db.query(fs.readFileSync(__dirname+'/05-access.sql','utf8'));
  await db.query("UPDATE public.users SET role='superadmin',permissions='{}',access_version=access_version+1 WHERE id=$1",[id]);
  await db.query('DELETE FROM public.user_tokens WHERE user_id=$1',[id]);
  await db.query("INSERT INTO public.admin_audit_log(action,target_type,target_id) VALUES ('bootstrap.superadmin','user',$1)",[String(id)]);
  // Only locally generated hex is interpolated. PostgreSQL DDL does not accept bind parameters here.
  if (![password,authPassword].every(value => /^[a-f0-9]{96}$/.test(value))) throw new Error('INVALID_RUNTIME_SECRET');
  await db.query("SET LOCAL password_encryption='scram-sha-256'");
  await db.query("CREATE ROLE backendstack_runtime LOGIN IN ROLE backendstack_app PASSWORD '"+password+"'");
  await db.query("CREATE ROLE backendstack_credentials LOGIN IN ROLE backendstack_auth PASSWORD '"+authPassword+"'");
  await db.query("INSERT INTO public._migrations(filename) VALUES ($1)",[key]);
  // Managed PostgreSQL owners may require temporary membership for SET ROLE.
  await db.query('GRANT backendstack_runtime, backendstack_credentials TO CURRENT_USER');
  await db.query('SET LOCAL ROLE backendstack_credentials');
  await verifyAuth(db);
  await db.query('RESET ROLE');
  await db.query('SET LOCAL ROLE backendstack_runtime');
  await verifyRuntime(db);
  await db.query('RESET ROLE');
  await db.query('REVOKE backendstack_runtime, backendstack_credentials FROM CURRENT_USER');
}

async function main() {
  if (!target) throw new Error('BOOTSTRAP_EMAIL_REQUIRED');
  const original = fs.readFileSync('.env','utf8');
  const env = dotenv.parse(original);
  dotenv.config({path:['.env','.env.migration.local'],quiet:true});
  for (const name of ['DB_HOST','DB_PORT','DB_NAME','DB_USER','DB_PASSWORD','AUTH_DB_USER','AUTH_DB_PASSWORD']) {
    if (process.env[name] !== env[name]) throw new Error('CONFLICTING_DATABASE_SETTINGS');
  }
  const owner = databasePool('migration');
  const password = secret();
  const authPassword = secret();
  const generated = {
    DB_USER:'backendstack_runtime', DB_PASSWORD:password,
    AUTH_DB_USER:'backendstack_credentials', AUTH_DB_PASSWORD:authPassword,
    JWT_SECRET:secret(), JWT_REFRESH_SECRET:secret(),
  };
  const db = await owner.connect();
  try {
    await db.query('BEGIN');
    await migrate(db,password,authPassword,target);
    if (!apply) {
      await db.query('ROLLBACK');
      console.log('Verified migration and target account. Dry run rolled back.');
      return;
    }
    // Keep a recovery file before committing. The owner login stays separate.
    let runtime = original;
    for (const [name,value] of Object.entries(generated)) {
      const line = name+'="'+value+'"';
      const pattern = new RegExp('^'+name+'=.*$','m');
      runtime = pattern.test(runtime) ? runtime.replace(pattern,()=>line) : runtime+'\n'+line+'\n';
    }
    const parsed = dotenv.parse(runtime);
    if (Object.keys(generated).some(name => parsed[name] !== generated[name])) throw new Error('CHECK_ENV_FORMAT');
    fs.writeFileSync(staged,runtime,{mode:0o600,flag:'wx'});
    await db.query('COMMIT');
    const settings = { ...process.env, ...generated };
    const authPool = databasePool('auth',settings);
    try { await verifyAuth(authPool); } finally { await authPool.end(); }
    const runtimePool = databasePool('runtime',settings);
    try { await verifyRuntime(runtimePool); } finally { await runtimePool.end(); }
    if (fs.readFileSync('.env','utf8') !== original) throw new Error('ENV_CHANGED');
    fs.renameSync(staged,'.env');
    console.log('Security migration committed. Verified restricted runtime and updated local settings.');
  } catch (error) {
    await db.query('ROLLBACK').catch(()=>{});
    throw error;
  } finally {
    db.release();
    await owner.end();
  }
}
if (require.main === module) main().catch(error => {
  const safe = /^[A-Z_]+$/.test(error.message) ? error.message : error.name;
  console.error('Access installation stopped',error.code || safe);
  process.exitCode = 1;
});
module.exports = { migrate };

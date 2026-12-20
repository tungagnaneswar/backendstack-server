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
const migrationFile = '.env.migration.local';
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
  dotenv.config({quiet:true});
  if (process.env.DATABASE_URL !== env.DATABASE_URL) throw new Error('CONFLICTING_DATABASE_URL');
  const owner = databasePool(env.DATABASE_URL);
  const password = secret();
  const url = new URL(env.DATABASE_URL);
  url.username = 'backendstack_runtime';
  url.password = password;
  const authPassword = secret();
  const authUrl = new URL(env.DATABASE_URL);
  authUrl.username = 'backendstack_credentials';
  authUrl.password = authPassword;
  const db = await owner.connect();
  try {
    await db.query('BEGIN');
    await migrate(db,password,authPassword,target);
    if (!apply) {
      await db.query('ROLLBACK');
      console.log('Verified migration and target account. Dry run rolled back.');
      return;
    }
    // Keep recovery files before committing. Never overwrite an existing secret file.
    const save = (file,data) => fs.writeFileSync(file,data,{mode:0o600,flag:'wx'});
    let runtime = original;
    for (const [name,value] of Object.entries({
      DATABASE_URL:url.toString(), AUTH_DATABASE_URL:authUrl.toString(), JWT_SECRET:secret(), JWT_REFRESH_SECRET:secret(),
      DATABASE_CA_FILE:process.env.DATABASE_CA_FILE,
    })) {
      if (!value) continue;
      const line = name+'="'+value.replaceAll('\\','/')+'"';
      const pattern = new RegExp('^'+name+'=.*$','m');
      runtime = pattern.test(runtime) ? runtime.replace(pattern,()=>line) : runtime+'\n'+line+'\n';
    }
    if (dotenv.parse(runtime).DATABASE_URL !== url.toString()) throw new Error('CHECK_ENV_FORMAT');
    save(staged,runtime);
    save(migrationFile,'MIGRATION_DATABASE_URL="'+env.DATABASE_URL+'"\n');
    await db.query('COMMIT');
    const authPool = databasePool(authUrl.toString());
    try { await verifyAuth(authPool); } finally { await authPool.end(); }
    const runtimePool = databasePool(url.toString());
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

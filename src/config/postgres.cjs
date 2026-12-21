'use strict';
const { readFileSync } = require('node:fs');
const { Pool } = require('pg');

const prefixes = { runtime: 'DB', auth: 'AUTH_DB', migration: 'MIGRATION_DB' };

function options(role, env = process.env) {
  if (!Object.hasOwn(prefixes, role)) throw new Error('Unknown database role');
  function required(key) {
    const value = env[key];
    if (typeof value !== 'string' || !value.trim()) throw new Error('Missing ' + key);
    return value;
  }
  const prefix = prefixes[role];
  const host = required('DB_HOST').trim();
  if (/[\s/@?#\\]/.test(host)) throw new Error('Invalid DB_HOST');
  const port = required('DB_PORT').trim();
  if (!/^\d+$/.test(port) || Number(port) < 1 || Number(port) > 65535) throw new Error('Invalid DB_PORT');
  const ca = env.DATABASE_CA_PEM?.replace(/\\n/g, '\n') ||
    (env.DATABASE_CA_FILE && readFileSync(env.DATABASE_CA_FILE, 'utf8'));
  return {
    host,
    port: Number(port),
    database: required('DB_NAME'),
    user: required(prefix + '_USER'),
    password: required(prefix + '_PASSWORD'),
    ssl: { rejectUnauthorized: true, ...(ca ? { ca } : {}) },
    connectionTimeoutMillis: 10000,
  };
}

function databasePool(role, env = process.env) {
  const pool = new Pool(options(role, env));
  pool.on('error', error => console.error('PostgreSQL pool error',error.code || error.name));
  return pool;
}

async function verifyRuntime(db) {
  const result = await db.query(`
    SELECT NOT (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole)
      AND pg_has_role(current_user,'backendstack_app','USAGE')
      AND NOT has_schema_privilege(current_user,'public','CREATE')
      AND NOT has_column_privilege(current_user,'public.users','role','UPDATE')
      AND NOT has_function_privilege(current_user,'bs.issue(int,int,uuid,text,text)','EXECUTE')
      AND NOT has_table_privilege(current_user,'public.user_tokens','SELECT')
      AND NOT EXISTS (SELECT FROM pg_class WHERE relnamespace='public'::regnamespace
        AND relkind IN ('r','p') AND pg_has_role(current_user,relowner,'USAGE'))
      AND row_security_active('public.users') AND row_security_active('public.payments')
      AND row_security_active('public.user_profile') AND bs.actor() IS NULL AS safe
    FROM pg_roles WHERE rolname=current_user`);
  if (!result.rows[0]?.safe) throw Object.assign(new Error('Unsafe runtime login'), {code:'UNSAFE_RUNTIME'});
}
async function verifyAuth(db) {
  const result = await db.query(`
    SELECT NOT (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole)
      AND pg_has_role(current_user,'backendstack_auth','USAGE')
      AND NOT has_schema_privilege(current_user,'public','CREATE')
      AND NOT has_any_column_privilege(current_user,'public.users','SELECT')
      AND NOT has_function_privilege(current_user,'bs.actor()','EXECUTE')
      AND has_function_privilege(current_user,'bs.issue(int,int,uuid,text,text)','EXECUTE') AS safe
    FROM pg_roles WHERE rolname=current_user`);
  if (!result.rows[0]?.safe) throw Object.assign(new Error('Unsafe authentication login'), {code:'UNSAFE_AUTH'});
}
module.exports = { databasePool, options, verifyRuntime, verifyAuth };

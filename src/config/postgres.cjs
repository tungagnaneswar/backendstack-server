'use strict';
const { readFileSync } = require('node:fs');
const { Pool } = require('pg');

function options(connectionString, env = process.env) {
  if (!connectionString) throw new Error('Missing database connection string');
  const url = new URL(connectionString);
  if (!['postgresql:', 'postgres:'].includes(url.protocol)) throw new Error('Invalid database URL');
  // pg parses URL options after the ssl object. Only retain known-safe
  // provider parameters so sslmode=require cannot override verification.
  for (const key of [...url.searchParams.keys()]) {
    if (!['application_name','channel_binding'].includes(key)) url.searchParams.delete(key);
  }
  const ca = env.DATABASE_CA_PEM?.replace(/\\n/g, '\n') ||
    (env.DATABASE_CA_FILE && readFileSync(env.DATABASE_CA_FILE, 'utf8'));
  return {
    connectionString: url.toString(),
    ssl: { rejectUnauthorized: true, ...(ca ? { ca } : {}) },
    connectionTimeoutMillis: 10000,
  };
}

function databasePool(connectionString) {
  const pool = new Pool(options(connectionString));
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

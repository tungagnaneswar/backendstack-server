'use strict';
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const marker = 'backendstack-08-library';

async function install(db) {
  await db.query("SET LOCAL lock_timeout='5s'");
  await db.query("SET LOCAL statement_timeout='30s'");
  await db.query('SELECT pg_advisory_xact_lock(hashtext($1))', [marker]);
  const prior = await db.query('SELECT 1 FROM public._migrations WHERE filename=$1', [marker]);
  if (prior.rows.length) return false;
  const sql = readFileSync(join(__dirname, '08-library.sql'), 'utf8');
  if (db.exec) await db.exec(sql);
  else await db.query(sql);
  await db.query('INSERT INTO public._migrations(filename) VALUES ($1)', [marker]);
  return true;
}

async function main() {
  require('dotenv').config({ quiet: true });
  const pool = require('../../src/config/migrations.cjs');
  const db = await pool.connect();
  try {
    await db.query('BEGIN');
    const changed = await install(db);
    const apply = changed && process.argv.includes('--apply');
    await db.query(apply ? 'COMMIT' : 'ROLLBACK');
    console.log(!changed ? 'Content permissions already installed.' :
      apply ? 'Content permissions installed.' : 'Content migration verified and rolled back.');
  } catch (error) {
    await db.query('ROLLBACK');
    throw error;
  } finally {
    db.release();
    await pool.end();
  }
}

if (require.main === module) main().catch(error => {
  console.error('Content migration stopped', error.code || error.name);
  process.exitCode = 1;
});
module.exports = { install };

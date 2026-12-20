// Apply the module DDL and first catalog together. Dry run unless --apply is passed.
require('dotenv').config({ quiet: true });
const { readFileSync } = require('node:fs');
const path = require('node:path');
const pool = require('../../src/config/migrations.cjs');
const { buildCatalog, loadCatalog } = require('./catalog-seed.cjs');

const key = 'backendstack-01-modules-and-catalog';
async function install() {
  const tables = buildCatalog();
  const sql = readFileSync(path.join(__dirname, '01-modules.sql'), 'utf8').trimEnd();
  if (!sql.endsWith('COMMIT;')) throw new Error('Expected a transaction in 01-modules.sql');
  const db = await pool.connect();
  try {
    await db.query('BEGIN');
    await db.query("SET LOCAL lock_timeout = '5s'");
    await db.query('SELECT pg_advisory_xact_lock(hashtext($1))', [key]);
    const done = await db.query('SELECT 1 FROM public._migrations WHERE filename = $1', [key]);
    if (done.rowCount) {
      console.log('Catalog already installed. No changes.');
      await db.query('ROLLBACK');
      return;
    }
    await db.query('LOCK TABLE public.courses IN SHARE ROW EXCLUSIVE MODE');
    if ((await db.query('SELECT 1 FROM public.courses LIMIT 1')).rowCount) {
      throw new Error('Existing courses require explicit slug mapping. Import stopped.');
    }
    // Keep the source file independently runnable, but own its transaction here.
    await db.query(sql.replace(/^BEGIN;$/m, '').slice(0, -'COMMIT;'.length));
    await loadCatalog(db, tables);
    const counts = await db.query([...tables.keys()].map(name =>
      `SELECT '${name}' AS catalog, count(*)::int AS total FROM public."${name}"`).join(' UNION ALL '));
    for (const { catalog, total } of counts.rows) {
      if (tables.get(catalog).length !== total) throw new Error('Count mismatch for ' + catalog);
    }
    console.table(counts.rows);
    await db.query('INSERT INTO public._migrations(filename) VALUES ($1)', [key]);
    const apply = process.argv.includes('--apply');
    await db.query(apply ? 'COMMIT' : 'ROLLBACK');
    console.log(apply ? 'Committed schema and initial catalog.' : 'Dry run rolled back.');
  } catch (error) {
    await db.query('ROLLBACK');
    throw error;
  } finally {
    db.release();
  }
}

install().catch(error => {
  console.error(error.code, error.message, error.constraint ?? '');
  process.exitCode = 1;
}).finally(() => pool.end());

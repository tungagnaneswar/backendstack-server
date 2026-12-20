'use strict';
const { readFileSync } = require('node:fs');
const path = require('node:path');
const { testRuntime } = require('../prisma/design/test-runtime.cjs');

async function fixture(t) {
  const { PGlite } = require('@electric-sql/pglite');
  const db = new PGlite();
  t.after(() => db.close());
  for (const name of ['00-empty-only','01-modules','05-access']) {
    await db.exec(readFileSync(path.resolve(__dirname,'../prisma/design',name+'.sql'),'utf8'));
  }
  const pool = testRuntime(db);
  require.cache[require.resolve('../src/config/db.cjs')] = { exports: pool };
  require.cache[require.resolve('../src/config/auth-db.cjs')] = { exports: testRuntime(db,true) };
  return { pool, db };
}
module.exports = { fixture };

'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { PGlite } = require('@electric-sql/pglite');
const postgres = require('../prisma/curriculum/postgresql.cjs');
const mongo = require('../prisma/curriculum/mongodb.cjs');

test('PostgreSQL lessons run in order in one practice session', async () => {
  const db = new PGlite();
  try {
    const results = {};
    for (const lesson of postgres.lessons) {
      const statements = await db.exec(lesson.code);
      results[lesson.slug] = statements.flatMap(statement => statement.rows);
    }
    assert.deepEqual(results['branch-stock'], [
      { book_id: 7, branches: 2, copies: 1 },
      { book_id: 9, branches: 1, copies: 3 },
    ]);
    assert.deepEqual(results['stock-upsert'], [{ available: 2 }, { available: 2 }]);
    assert.deepEqual(results['branch-ranking'].map(r => [r.branch, r.pickup_rank, r.total]),
      [['East', 1, 1], ['West', 2, 1], ['East', 1, 3]]);
    assert.deepEqual(results['edition-jsonb'], [
      { id: 7, reported: true, audio: true }, { id: 9, reported: false, audio: false },
    ]);
    assert.deepEqual(results['active-holds'], [{ id: 1 }, { id: 2 }]);
    assert.equal(results['pickup-plan'].filter(row => row['QUERY PLAN'].startsWith('Limit')).length, 2);
    assert.deepEqual(results['reserve-and-record'], [{ reader: 'Maya', book_id: 7, available: 0 }]);
    const stock = await db.query('SELECT count(*) AS shelves, sum(available) AS copies FROM stock');
    assert.deepEqual(stock.rows, [{ shelves: 3, copies: 4 }]);
  } finally {
    await db.close();
  }
});

test('MongoDB lesson blocks parse as shell JavaScript', () => {
  const { Script } = require('node:vm');
  for (const { slug, code } of mongo.lessons) {
    new Script(code, { filename: slug + '.js' });
  }
});

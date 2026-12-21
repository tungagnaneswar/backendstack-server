'use strict';
const { AsyncLocalStorage } = require('node:async_hooks');
const context = new AsyncLocalStorage();

function runSession(sid, work) {
  return context.run({ sid }, work);
}

function verifiedWebhook(work) {
  return context.run({ webhook: 'verified' }, work);
}

// true makes both settings transaction-local. A pooled connection must never
// carry an account or a verified webhook into the next request.
async function scopedQuery(pool, sql, params) {
  const scope = context.getStore();
  if (!scope) return pool.query(sql, params);
  return scopedTransaction(pool, client => client.query(sql, params));
}

async function scopedTransaction(pool, work) {
  const scope = context.getStore();
  if (!scope) throw new Error("Missing database session");
  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    await client.query("SELECT set_config('bs.session',$1,true)", [scope.sid || '']);
    const result = await work(client);
    await client.query('COMMIT');
    return result;
  } catch (error) {
    await client.query('ROLLBACK').catch(() => {});
    throw error;
  } finally {
    client.release();
  }
}

function scopedPrisma(work) {
  const prisma = require('./prisma.cjs');
  const scope = context.getStore();
  if (!scope) throw new Error('Missing database context');
  return prisma.$transaction(async tx => {
    await tx.$executeRaw`SELECT set_config('bs.session',${scope.sid || ''},true),
      set_config('bs.webhook',${scope.webhook || ''},true)`;
    return work(tx);
  });
}

module.exports = { runSession, verifiedWebhook, scopedQuery, scopedTransaction, scopedPrisma };

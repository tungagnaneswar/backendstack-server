'use strict';
const { scopedQuery } = require('../../config/session.cjs');

function accounts(pool, credentials) {
  const one = async (sql, args) => (await scopedQuery(pool, sql, args)).rows[0];
  const auth = async (sql, args) => (await credentials.query(sql, args)).rows[0];
  return {
    lookup: email => auth('SELECT * FROM bs.lookup($1)', [email]),
    register: (name,email,hash) => auth('SELECT * FROM bs.register($1,$2,$3)', [name,email,hash]),
    issue: async (id,version,sid,digest,previous) =>
      (await auth('SELECT bs.issue($1,$2,$3,$4,$5) AS ok', [id,version,sid,digest,previous])).ok,
    logout: digest => auth('SELECT bs.logout($1)', [digest]),
    current: () => one(`SELECT id,email,name,role,permissions,created_at FROM public.users
      WHERE id=bs.actor() AND NOT suspended`),
  };
}

module.exports = { accounts };

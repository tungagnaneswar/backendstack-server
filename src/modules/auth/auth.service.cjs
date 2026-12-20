'use strict';
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const crypto = require('node:crypto');
const { runSession } = require('../../config/session.cjs');
const { accounts } = require('./accounts.cjs');
const store = accounts(require('../../config/db.cjs'), require('../../config/auth-db.cjs'));
const hash = token => crypto.createHash('sha256').update(token).digest('hex');
const refreshSecret = () => process.env.JWT_REFRESH_SECRET;

async function authenticateUser({ email, password }) {
  const record = await store.lookup(email);
  if (!record || !await bcrypt.compare(password, record.password)) throw new Error('Invalid credentials.');
  return record;
}

async function registerUser({ name, email, password }) {
  return store.register(name, email, await bcrypt.hash(password, 12));
}

async function generateTokens({ id, access_version }, previous = null) {
  const sid = crypto.randomUUID();
  const accessToken = jwt.sign({ id, sid, type: 'access' }, process.env.JWT_SECRET, { expiresIn: '15m' });
  const refreshToken = jwt.sign({ id, sid, access_version, type: 'refresh' }, refreshSecret(), { expiresIn: '7d' });
  // Consume the old token and insert the replacement atomically, including
  // when two tabs try to rotate the same token at the same time.
  if (!await store.issue(id, access_version, sid, hash(refreshToken), previous)) {
    throw new Error('Session expired.');
  }
  const user = await runSession(sid, store.current);
  if (!user) throw new Error('Session expired.');
  return { accessToken, refreshToken, user };
}

function refreshTokens(token) {
  const data = jwt.verify(token, refreshSecret(), { algorithms: ['HS256'] });
  if (data.type !== 'refresh' || !data.exp || !Number.isInteger(data.id) ||
      !Number.isInteger(data.access_version)) throw new Error('Session expired.');
  return generateTokens(data, hash(token));
}

module.exports = {
  authenticateUser, registerUser, generateTokens, refreshTokens,
  revokeRefreshToken: token => store.logout(hash(token)),
};

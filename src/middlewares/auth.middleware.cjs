'use strict';
const jwt = require('jsonwebtoken');
const { runSession } = require('../config/session.cjs');
const { sendError } = require('../utils/response.cjs');
const { accounts } = require('../modules/auth/accounts.cjs');

function authenticate(store) {
  return async function authMiddleware(req, res, next) {
    res.set('Cache-Control', 'private, no-store');
    const token = req.cookies?.accessToken || req.get('Authorization')?.match(/^Bearer (\S+)$/)?.[1];
    if (!token) return sendError(res, 'Sign in to continue.', 401);
    let data;
    try {
      data = jwt.verify(token, process.env.JWT_SECRET, { algorithms: ['HS256'] });
      if (data.type !== 'access' || !data.exp || !Number.isInteger(data.id) ||
          typeof data.sid !== 'string' || !/^[a-f0-9-]{36}$/i.test(data.sid)) throw new Error();
    } catch {
      return sendError(res, 'Session expired.', 401);
    }
    return runSession(data.sid, async () => {
      try {
        const user = await store.current();
        if (!user || user.id !== data.id || !['user','admin','superadmin'].includes(user.role)) {
          return sendError(res, 'Session expired.', 401);
        }
        req.user = user;
      } catch {
        return sendError(res, 'Unable to verify your account.', 503);
      }
      return next();
    });
  };
}

module.exports = authenticate({ current: () => accounts(require('../config/db.cjs')).current() });
module.exports.authenticate = authenticate;

'use strict';

const { sendError } = require('../utils/response.cjs');

/**
 * Middleware that allows access only to users with role = 'admin'.
 * Must be used AFTER authMiddleware (which sets req.user).
 */
function adminMiddleware(req, res, next) {
  if (!req.user) {
    return sendError(res, 'Authentication required.', 401);
  }
  if (req.user.role !== 'admin') {
    return sendError(res, 'Access denied. Admins only.', 403);
  }
  next();
}

module.exports = adminMiddleware;

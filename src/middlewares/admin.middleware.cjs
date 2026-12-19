'use strict';

const { sendError } = require('../utils/response.cjs');

// Use after authentication. Payment reports retain their existing admin-only policy.
function allowRoles(...roles) {
  return function checkRole(req, res, next) {
    if (!req.user) return sendError(res, 'Authentication required.', 401);
    if (!roles.includes(req.user.role)) return sendError(res, 'Access denied. Admins only.', 403);
    return next();
  };
}

module.exports = allowRoles('admin');
module.exports.requireAdmin = allowRoles('admin', 'superadmin');

'use strict';
const { sendError } = require('../utils/response.cjs');

const permissions = ['content', 'users', 'analytics', 'support', 'billing'];
function requirePermission(permission) {
  if (!permissions.includes(permission)) throw new Error('Unknown permission');
  return (req, res, next) => {
    const user = req.user;
    if (user?.role === 'superadmin' ||
        (user?.role === 'admin' && user.permissions?.includes(permission))) return next();
    return sendError(res, 'This action requires permission.', 403);
  };
}

function superadminOnly(req, res, next) {
  if (req.user?.role !== 'superadmin') return sendError(res, 'Superadmin access required.', 403);
  return next();
}

module.exports = { permissions, requirePermission, superadminOnly };

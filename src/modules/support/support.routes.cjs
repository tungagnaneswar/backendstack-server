'use strict';

const express = require('express');
const router = express.Router();
const jwt = require('jsonwebtoken');

const controller = require('./support.controller.cjs');
const { sendError } = require('../../utils/response.cjs');

/**
 * Flexible admin guard:
 * Accepts:
 * 1. Standard Admin JWT (Bearer token or cookie) with role === 'admin'
 * 2. OR Valid x-admin-key header / admin_key query matching process.env.ADMIN_SECRET || 'gnanadhan-admin-2026'
 */
function flexibleAdminGuard(req, res, next) {
  const adminSecret = process.env.ADMIN_SECRET || 'gnanadhan-admin-2026';
  const providedKey = req.headers['x-admin-key'] || req.query.admin_key;

  // 1. Check API Key
  if (providedKey && providedKey === adminSecret) {
    return next();
  }

  // 2. Check JWT
  const token = req.cookies?.accessToken || (req.headers.authorization?.startsWith('Bearer ') ? req.headers.authorization.split(' ')[1] : null);
  if (token) {
    try {
      const decoded = jwt.verify(token, process.env.JWT_SECRET || 'your_super_secret_key_here');
      if (decoded && (decoded.role === 'admin' || decoded.role === 'superadmin')) {
        req.user = decoded;
        return next();
      }
    } catch (_) {
      // Fall through to 401/403
    }
  }

  // In development, if neither is configured, allow access with a warning
  if (process.env.NODE_ENV === 'development' && !providedKey && !token) {
    return next();
  }

  return sendError(res, 'Unauthorized: Admin access required to view gift cards.', 401);
}

// ── Public Endpoints ─────────────────────────────────────────────────────────
router.post('/gift-card', controller.submitGiftCard);
router.post('/feedback',  controller.submitFeedback);

// ── Admin Protected Endpoints ───────────────────────────────────────────────
router.get('/gift-cards',         flexibleAdminGuard, controller.getGiftCards);
router.patch('/gift-cards/:id',   flexibleAdminGuard, controller.updateGiftCardStatus);
router.get('/feedback',           flexibleAdminGuard, controller.getFeedback);

module.exports = router;

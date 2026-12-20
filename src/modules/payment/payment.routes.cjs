'use strict';

const express = require('express');
const router = express.Router();

const authMiddleware  = require('../../middlewares/auth.middleware.cjs');
const { requirePermission } = require('../../middlewares/admin.middleware.cjs');
const billing = requirePermission('billing');
const ctrl            = require('./payment.controller.cjs');
const {
  validateCreateOrder,
  validateVerifyPayment,
  validateCancelSubscription,
  validateAdminPaymentsQuery,
} = require('./payment.validator.cjs');

// ── Public ──────────────────────────────────────────────────────────────────
// GET  /api/payments/plans         → list all active subscription plans
router.get('/plans', ctrl.getPlans);

// POST /api/payments/webhook       → Razorpay webhook (raw body, public)
router.post('/webhook', ctrl.webhook);

// ── Authenticated ────────────────────────────────────────────────────────────
// POST /api/payments/orders        → create a Razorpay order
router.post('/orders', authMiddleware, validateCreateOrder, ctrl.createOrder);

// POST /api/payments/verify        → verify payment & activate subscription
router.post('/verify', authMiddleware, validateVerifyPayment, ctrl.verifyPayment);

// GET  /api/payments/subscriptions/me → current user's active subscription
router.get('/subscriptions/me', authMiddleware, ctrl.getMySubscription);

// GET  /api/payments/history       → current user's payment history
router.get('/history', authMiddleware, ctrl.getMyPaymentHistory);

// DELETE /api/payments/subscriptions/:subscriptionId → cancel subscription
router.delete(
  '/subscriptions/:subscriptionId',
  authMiddleware,
  validateCancelSubscription,
  ctrl.cancelSubscription
);

// ── Admin ────────────────────────────────────────────────────────────────────
// GET  /api/payments/admin/all     → all payments (paginated, filterable)
router.get('/admin/all', authMiddleware, billing, validateAdminPaymentsQuery, ctrl.adminGetAllPayments);

// GET  /api/payments/admin/stats   → revenue statistics
router.get('/admin/stats', authMiddleware, billing, ctrl.adminGetRevenueStats);

module.exports = router;

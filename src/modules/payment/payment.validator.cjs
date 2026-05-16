'use strict';

const { sendError } = require('../../utils/response.cjs');

// ── Helpers ──────────────────────────────────────────────────────────────────

const isValidUUID = (v) =>
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(v);

// ══════════════════════════════════════════════════════════════════════════════
//  validateCreateOrder
//  POST /api/payments/orders
//  Body: { planId }
// ══════════════════════════════════════════════════════════════════════════════
const validateCreateOrder = (req, res, next) => {
  const { planId } = req.body;

  if (!planId || typeof planId !== 'string' || !isValidUUID(planId)) {
    return sendError(res, 'planId must be a valid UUID.', 400);
  }

  next();
};

// ══════════════════════════════════════════════════════════════════════════════
//  validateVerifyPayment
//  POST /api/payments/verify
//  Body: { razorpayOrderId, razorpayPaymentId, razorpaySignature }
// ══════════════════════════════════════════════════════════════════════════════
const validateVerifyPayment = (req, res, next) => {
  const { razorpayOrderId, razorpayPaymentId, razorpaySignature } = req.body;

  if (!razorpayOrderId || typeof razorpayOrderId !== 'string') {
    return sendError(res, 'razorpayOrderId is required.', 400);
  }
  if (!razorpayPaymentId || typeof razorpayPaymentId !== 'string') {
    return sendError(res, 'razorpayPaymentId is required.', 400);
  }
  if (!razorpaySignature || typeof razorpaySignature !== 'string') {
    return sendError(res, 'razorpaySignature is required.', 400);
  }

  next();
};

// ══════════════════════════════════════════════════════════════════════════════
//  validateCancelSubscription
//  DELETE /api/payments/subscriptions/:subscriptionId
// ══════════════════════════════════════════════════════════════════════════════
const validateCancelSubscription = (req, res, next) => {
  const { subscriptionId } = req.params;

  if (!subscriptionId || !isValidUUID(subscriptionId)) {
    return sendError(res, 'subscriptionId must be a valid UUID.', 400);
  }

  next();
};

// ══════════════════════════════════════════════════════════════════════════════
//  validateAdminPaymentsQuery
//  GET /api/payments/admin/all  (query params)
// ══════════════════════════════════════════════════════════════════════════════
const validateAdminPaymentsQuery = (req, res, next) => {
  const VALID_STATUSES = ['created', 'paid', 'failed', 'refunded'];

  let { status, limit = '50', offset = '0' } = req.query;

  if (status && !VALID_STATUSES.includes(status)) {
    return sendError(
      res,
      `Invalid status. Must be one of: ${VALID_STATUSES.join(', ')}.`,
      400
    );
  }

  limit  = parseInt(limit, 10);
  offset = parseInt(offset, 10);

  if (isNaN(limit) || limit < 1 || limit > 200) {
    return sendError(res, 'limit must be a number between 1 and 200.', 400);
  }
  if (isNaN(offset) || offset < 0) {
    return sendError(res, 'offset must be a non-negative number.', 400);
  }

  req.query.limit  = limit;
  req.query.offset = offset;

  next();
};

module.exports = {
  validateCreateOrder,
  validateVerifyPayment,
  validateCancelSubscription,
  validateAdminPaymentsQuery,
};

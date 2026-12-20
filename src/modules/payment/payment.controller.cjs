'use strict';

const crypto = require('crypto');
const logger = require('../../utils/logger.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');
const paymentService = require('./payment.service.cjs');

// ══════════════════════════════════════════════════════════════════════════════
//  PLANS
// ══════════════════════════════════════════════════════════════════════════════

/**
 * GET /api/payments/plans
 * Public – returns all active subscription plans.
 */
async function getPlans(req, res) {
  try {
    const plans = await paymentService.getPlans();
    sendSuccess(res, plans);
  } catch (error) {
    logger.error('getPlans error:', error.code || error.name);
    sendError(res, 'Failed to fetch subscription plans.', 500);
  }
}

// ══════════════════════════════════════════════════════════════════════════════
//  ORDERS
// ══════════════════════════════════════════════════════════════════════════════

/**
 * POST /api/payments/orders
 * Auth required.
 * Body: { planId }
 * Creates a Razorpay order and returns the order details needed by the frontend.
 */
async function createOrder(req, res) {
  try {
    const { planId } = req.body;
    const userId = req.user.id;

    const { razorpayOrder, payment } = await paymentService.createOrder({ userId, planId });

    sendSuccess(res, {
      orderId:    razorpayOrder.id,
      amount:     razorpayOrder.amount,       // paise
      currency:   razorpayOrder.currency,
      keyId:      process.env.RAZORPAY_KEY_ID,
      paymentId:  payment.id,                 // our internal DB id
    }, 201);
  } catch (error) {
    logger.error('createOrder error:', error.code || error.name);
    if (error.message.includes('not found') || error.message.includes('inactive')) {
      return sendError(res, error.message, 404);
    }
    if (error.message.includes('credentials')) {
      return sendError(res, 'Payment gateway not configured.', 503);
    }
    sendError(res, 'Failed to create payment order.', 500);
  }
}

// ══════════════════════════════════════════════════════════════════════════════
//  VERIFY
// ══════════════════════════════════════════════════════════════════════════════

/**
 * POST /api/payments/verify
 * Auth required.
 * Body: { razorpayOrderId, razorpayPaymentId, razorpaySignature }
 * Verifies the Razorpay payment signature and activates the subscription.
 */
async function verifyPayment(req, res) {
  try {
    const { razorpayOrderId, razorpayPaymentId, razorpaySignature } = req.body;

    const result = await paymentService.verifyAndActivate({
      userId: req.user.id,
      razorpayOrderId,
      razorpayPaymentId,
      razorpaySignature,
    });

    sendSuccess(res, {
      message:      'Payment verified. Subscription activated.',
      subscription: result.subscription,
      payment:      { id: result.payment.id, status: result.payment.status },
    });
  } catch (error) {
    logger.error('verifyPayment error:', error.code || error.name);
    if (error.message.includes('signature')) {
      return sendError(res, 'Payment verification failed. Invalid signature.', 400);
    }
    if (error.message.includes('already processed')) {
      return sendError(res, 'Payment already processed.', 409);
    }
    if (error.message.includes('not found')) {
      return sendError(res, error.message, 404);
    }
    sendError(res, 'Payment verification failed.', 500);
  }
}

// ══════════════════════════════════════════════════════════════════════════════
//  WEBHOOK  (raw body — must be registered before express.json())
// ══════════════════════════════════════════════════════════════════════════════

/**
 * POST /api/payments/webhook
 * Public (verified via HMAC signature in the header).
 * Razorpay sends events here directly.
 */
async function webhook(req, res) {
  const webhookSecret = process.env.RAZORPAY_WEBHOOK_SECRET;

  if (!webhookSecret || !req.rawBody) return sendError(res, 'Webhook unavailable.', 503);
  const signature = req.get('x-razorpay-signature');
  const digest = crypto.createHmac('sha256', webhookSecret).update(req.rawBody).digest();
  if (!signature || !/^[0-9a-f]{64}$/.test(signature) ||
      !crypto.timingSafeEqual(digest, Buffer.from(signature, 'hex'))) {
    return sendError(res, 'Invalid webhook signature.', 400);
  }
  const { event, payload } = req.body;
  logger.info(`Webhook received: ${event}`);

  try {
    const result = await require('../../config/session.cjs').verifiedWebhook(() => paymentService.handleWebhook({ event, payload }));
    res.status(200).json({ received: true, handled: result.handled, event: result.event });
  } catch (error) {
    logger.error('Webhook handler error:', error.code || error.name);
    sendError(res, 'Webhook processing failed.', 500);
  }
}

// ══════════════════════════════════════════════════════════════════════════════
//  USER – SUBSCRIPTION & PAYMENT HISTORY
// ══════════════════════════════════════════════════════════════════════════════

/**
 * GET /api/payments/subscriptions/me
 * Auth required.
 * Returns the authenticated user's current active subscription (or null).
 */
async function getMySubscription(req, res) {
  try {
    const subscription = await paymentService.getUserActiveSubscription(req.user.id);
    sendSuccess(res, subscription);
  } catch (error) {
    logger.error('getMySubscription error:', error.code || error.name);
    sendError(res, 'Failed to fetch subscription.', 500);
  }
}

/**
 * GET /api/payments/history
 * Auth required.
 * Returns the authenticated user's payment history.
 */
async function getMyPaymentHistory(req, res) {
  try {
    const history = await paymentService.getUserPaymentHistory(req.user.id);
    sendSuccess(res, history);
  } catch (error) {
    logger.error('getMyPaymentHistory error:', error.code || error.name);
    sendError(res, 'Failed to fetch payment history.', 500);
  }
}

/**
 * DELETE /api/payments/subscriptions/:subscriptionId
 * Auth required.
 * Cancels the user's active subscription.
 */
async function cancelSubscription(req, res) {
  try {
    const cancelled = await paymentService.cancelSubscription(
      req.user.id,
      req.params.subscriptionId
    );
    sendSuccess(res, { message: 'Subscription cancelled.', subscription: cancelled });
  } catch (error) {
    logger.error('cancelSubscription error:', error.code || error.name);
    if (error.message.includes('No active subscription')) {
      return sendError(res, error.message, 404);
    }
    sendError(res, 'Failed to cancel subscription.', 500);
  }
}

// ══════════════════════════════════════════════════════════════════════════════
//  ADMIN
// ══════════════════════════════════════════════════════════════════════════════

/**
 * GET /api/payments/admin/all
 * Admin only.
 * Query params: status?, limit?, offset?
 */
async function adminGetAllPayments(req, res) {
  try {
    const { status, limit, offset } = req.query;
    const payments = await paymentService.getAllPayments({ status, limit, offset });
    sendSuccess(res, payments);
  } catch (error) {
    logger.error('adminGetAllPayments error:', error.code || error.name);
    sendError(res, 'Failed to fetch payments.', 500);
  }
}

/**
 * GET /api/payments/admin/stats
 * Admin only.
 * Returns revenue statistics.
 */
async function adminGetRevenueStats(req, res) {
  try {
    const stats = await paymentService.getRevenueStats();
    sendSuccess(res, stats);
  } catch (error) {
    logger.error('adminGetRevenueStats error:', error.code || error.name);
    sendError(res, 'Failed to fetch revenue stats.', 500);
  }
}

module.exports = {
  getPlans,
  createOrder,
  verifyPayment,
  webhook,
  getMySubscription,
  getMyPaymentHistory,
  cancelSubscription,
  adminGetAllPayments,
  adminGetRevenueStats,
};

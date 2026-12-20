'use strict';
const { scopedPrisma } = require('../../config/session.cjs');

const crypto = require('crypto');
const Razorpay = require('razorpay');
const prisma = require('../../config/prisma.cjs');

// ─── Razorpay client (lazy-init so the server can start without keys in dev) ──
let _razorpay = null;
function getRazorpay() {
  if (!_razorpay) {
    if (!process.env.RAZORPAY_KEY_ID || !process.env.RAZORPAY_KEY_SECRET) {
      throw new Error('Razorpay credentials (RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET) are not configured.');
    }
    _razorpay = new Razorpay({
      key_id: process.env.RAZORPAY_KEY_ID,
      key_secret: process.env.RAZORPAY_KEY_SECRET,
    });
  }
  return _razorpay;
}

// ══════════════════════════════════════════════════════════════════════════════
//  SUBSCRIPTION PLANS
// ══════════════════════════════════════════════════════════════════════════════

/**
 * Fetch all active subscription plans.
 */
async function getPlans() {
  return await prisma.subscription_plans.findMany({
    where: { is_active: true },
    select: {
      id: true,
      name: true,
      display_name: true,
      description: true,
      price_inr: true,
      duration_days: true,
      features: true,
    },
    orderBy: { price_inr: 'asc' },
  });
}

/**
 * Fetch a single plan by id.
 */
async function getPlanById(planId, db = prisma) {
  return await db.subscription_plans.findFirst({
    where: { id: planId, is_active: true },
    select: {
      id: true,
      name: true,
      display_name: true,
      description: true,
      price_inr: true,
      duration_days: true,
      features: true,
    },
  });
}

// ══════════════════════════════════════════════════════════════════════════════
//  ORDERS  –  Step 1: create a Razorpay order and persist it
// ══════════════════════════════════════════════════════════════════════════════

/**
 * Create a Razorpay order for a subscription plan.
 * @returns {{ razorpayOrder, payment }} – razorpayOrder is the Razorpay object;
 *   payment is the DB row.
 */
async function createOrder({ userId, planId }) {
  // 1. Validate plan
  const plan = await getPlanById(planId);
  if (!plan) throw new Error('Subscription plan not found or inactive.');

  // 2. Create Razorpay order (amount in paise)
  const amountPaise = Math.round(Number(plan.price_inr) * 100);
  const razorpayOrder = await getRazorpay().orders.create({
    amount: amountPaise,
    currency: 'INR',
    receipt: `receipt_${String(userId).slice(0, 8)}_${Date.now()}`,
    notes: {
      user_id: String(userId),
      plan_id: planId,
      plan_name: plan.name,
    },
  });

  // 3. Persist payment record (status = 'created')
  const payment = await scopedPrisma(tx => tx.payments.create({
    data: {
      user_id: userId,
      plan_id: planId,
      razorpay_order_id: razorpayOrder.id,
      amount_inr: plan.price_inr,
      currency: 'INR',
      status: 'created',
    },
  }));

  return { razorpayOrder, payment };
}

// ══════════════════════════════════════════════════════════════════════════════
//  VERIFICATION  –  Step 2: verify signature, mark paid, activate subscription
// ══════════════════════════════════════════════════════════════════════════════

/**
 * Verify Razorpay payment signature and activate the user's subscription.
 */
async function verifyAndActivate(tx, { userId, razorpayOrderId, razorpayPaymentId, razorpaySignature }) {
  // 1. Verify HMAC signature
  const generatedSignature = crypto
    .createHmac('sha256', process.env.RAZORPAY_KEY_SECRET)
    .update(`${razorpayOrderId}|${razorpayPaymentId}`)
    .digest('hex');

  if (typeof razorpaySignature !== 'string' || !/^[0-9a-f]{64}$/.test(razorpaySignature) ||
      !crypto.timingSafeEqual(Buffer.from(generatedSignature), Buffer.from(razorpaySignature))) {
    throw new Error('Payment signature verification failed.');
  }

  // 2. Fetch the pending payment row
  const payment = await tx.payments.findUnique({
    where: { razorpay_order_id: razorpayOrderId, user_id: userId },
  });
  if (!payment) throw new Error('Payment record not found.');
  if (payment.status === 'paid') throw new Error('Payment already processed.');

  // 3. Fetch the plan to get duration
  const plan = await getPlanById(payment.plan_id, tx);
  if (!plan) throw new Error('Associated plan not found.');

  // Transaction for updating payment and subscription
  // 4. Update payment → paid
  const updatedPayment = await tx.payments.update({
    where: { id: payment.id, status: { not: 'paid' } },
    data: {
      razorpay_payment_id: razorpayPaymentId,
      razorpay_signature: razorpaySignature,
      status: 'paid',
      updated_at: new Date(),
    },
  });

  // 5. Expire any currently active subscriptions for this user
  await tx.user_subscriptions.updateMany({
    where: { user_id: payment.user_id, status: 'active' },
    data: { status: 'expired', updated_at: new Date() },
  });

  // 6. Create the new active subscription
  const expiresAt = new Date();
  expiresAt.setDate(expiresAt.getDate() + plan.duration_days);

  const subscription = await tx.user_subscriptions.create({
    data: {
      user_id: payment.user_id,
      plan_id: plan.id,
      payment_id: payment.id,
      status: 'active',
      expires_at: expiresAt,
    },
  });

  return { payment: updatedPayment, subscription };
}

// ══════════════════════════════════════════════════════════════════════════════
//  WEBHOOK  –  Razorpay event handler (alternative / complementary to verify)
// ══════════════════════════════════════════════════════════════════════════════

/**
 * Handle an incoming Razorpay webhook event.
 * Returns { handled: boolean, event: string }.
 */
async function handleWebhook(tx, { event, payload }) {
  const { payment: payloadPayment } = payload;
  const razorpayPaymentId = payloadPayment?.entity?.id;
  const razorpayOrderId   = payloadPayment?.entity?.order_id;

  if (!razorpayOrderId) return { handled: false, event };

  switch (event) {
    case 'payment.captured': {
      const payment = await tx.payments.findUnique({
        where: { razorpay_order_id: razorpayOrderId },
      });
      if (!payment || payment.status === 'paid') return { handled: true, event };

      const plan = await getPlanById(payment.plan_id, tx);
      const expiresAt = new Date();
      if (!plan) throw new Error('Associated plan not found.');
      expiresAt.setDate(expiresAt.getDate() + plan.duration_days);

      await tx.payments.update({
        where: { id: payment.id, status: { not: 'paid' } },
        data: {
          razorpay_payment_id: razorpayPaymentId,
          status: 'paid',
          updated_at: new Date(),
        },
      });

      await tx.user_subscriptions.updateMany({
        where: { user_id: payment.user_id, status: 'active' },
        data: { status: 'expired', updated_at: new Date() },
      });

      await tx.user_subscriptions.create({
        data: {
          user_id: payment.user_id,
          plan_id: plan.id,
          payment_id: payment.id,
          status: 'active',
          expires_at: expiresAt,
        },
      });
      return { handled: true, event };
    }

    case 'payment.failed': {
      const failureReason = payloadPayment?.entity?.error_description || 'Payment failed';
      await tx.payments.updateMany({
        where: { razorpay_order_id: razorpayOrderId, status: 'created' },
        data: {
          status: 'failed',
          failure_reason: failureReason,
          updated_at: new Date(),
        },
      });
      return { handled: true, event };
    }

    default:
      return { handled: false, event };
  }
}

// ══════════════════════════════════════════════════════════════════════════════
//  USER SUBSCRIPTION QUERIES
// ══════════════════════════════════════════════════════════════════════════════

/**
 * Get the current active subscription for a user (null if none).
 */
async function getUserActiveSubscription(tx, userId) {
  const sub = await tx.user_subscriptions.findFirst({
    where: {
      user_id: userId,
      status: 'active',
      expires_at: { gt: new Date() },
    },
    orderBy: { created_at: 'desc' },
    include: {
      subscription_plans: {
        select: {
          name: true,
          display_name: true,
          features: true,
          price_inr: true,
          duration_days: true,
        },
      },
    },
  });

  if (!sub) return null;

  const { subscription_plans, ...rest } = sub;
  return {
    ...rest,
    plan_name: subscription_plans.name,
    display_name: subscription_plans.display_name,
    features: subscription_plans.features,
    price_inr: subscription_plans.price_inr,
    duration_days: subscription_plans.duration_days,
  };
}

/**
 * Get the full payment history for a user.
 */
async function getUserPaymentHistory(tx, userId) {
  const payments = await tx.payments.findMany({
    where: { user_id: userId },
    orderBy: { created_at: 'desc' },
    include: {
      subscription_plans: { select: { display_name: true } },
    },
  });

  return payments.map(p => {
    const { subscription_plans, ...rest } = p;
    return {
      id: rest.id,
      razorpay_order_id: rest.razorpay_order_id,
      razorpay_payment_id: rest.razorpay_payment_id,
      amount_inr: rest.amount_inr,
      currency: rest.currency,
      status: rest.status,
      failure_reason: rest.failure_reason,
      created_at: rest.created_at,
      plan_name: subscription_plans?.display_name,
    };
  });
}

/**
 * Cancel a user's active subscription.
 */
async function cancelSubscription(tx, userId, subscriptionId) {
  const result = await tx.user_subscriptions.updateMany({
    where: { id: subscriptionId, user_id: userId, status: 'active' },
    data: {
      status: 'cancelled',
      cancelled_at: new Date(),
      updated_at: new Date(),
    },
  });

  if (result.count === 0) throw new Error('No active subscription found to cancel.');

  return await tx.user_subscriptions.findUnique({
    where: { id: subscriptionId },
  });
}

// ══════════════════════════════════════════════════════════════════════════════
//  ADMIN QUERIES
// ══════════════════════════════════════════════════════════════════════════════

/**
 * Get all payments (admin view) with optional filters.
 */
async function getAllPayments(tx, { status, limit = 50, offset = 0 } = {}) {
  const where = {};
  if (status) {
    where.status = status;
  }

  const payments = await tx.payments.findMany({
    where,
    orderBy: { created_at: 'desc' },
    take: limit,
    skip: offset,
    include: {
      users: { select: { email: true, name: true } },
      subscription_plans: { select: { display_name: true } },
    },
  });

  return payments.map(p => {
    const { users, subscription_plans, ...rest } = p;
    return {
      id: rest.id,
      razorpay_order_id: rest.razorpay_order_id,
      razorpay_payment_id: rest.razorpay_payment_id,
      amount_inr: rest.amount_inr,
      currency: rest.currency,
      status: rest.status,
      failure_reason: rest.failure_reason,
      created_at: rest.created_at,
      user_email: users?.email,
      user_name: users?.name,
      plan_name: subscription_plans?.display_name,
    };
  });
}

/**
 * Get revenue stats (admin).
 */
async function getRevenueStats(tx) {
  const now = new Date();
  const startOfMonth = new Date(now.getFullYear(), now.getMonth(), 1);

  const allPayments = await tx.payments.findMany({
    select: { status: true, amount_inr: true, created_at: true },
  });

  let total_paid_orders = 0;
  let total_revenue_inr = 0;
  let total_failed_orders = 0;
  let total_pending_orders = 0;
  let this_month_orders = 0;
  let this_month_revenue_inr = 0;

  for (const p of allPayments) {
    if (p.status === 'paid') {
      total_paid_orders++;
      total_revenue_inr += Number(p.amount_inr);
      if (p.created_at >= startOfMonth) {
        this_month_orders++;
        this_month_revenue_inr += Number(p.amount_inr);
      }
    } else if (p.status === 'failed') {
      total_failed_orders++;
    } else if (p.status === 'created') {
      total_pending_orders++;
    }
  }

  return {
    total_paid_orders,
    total_revenue_inr,
    total_failed_orders,
    total_pending_orders,
    this_month_orders,
    this_month_revenue_inr,
  };
}

// Keep provider network calls outside database transactions.
const withSession = fn => (...args) => scopedPrisma(tx => fn(tx, ...args));

module.exports = {
  getPlans,
  getPlanById,
  createOrder,
  verifyAndActivate: withSession(verifyAndActivate),
  handleWebhook: withSession(handleWebhook),
  getUserActiveSubscription: withSession(getUserActiveSubscription),
  getUserPaymentHistory: withSession(getUserPaymentHistory),
  cancelSubscription: withSession(cancelSubscription),
  getAllPayments: withSession(getAllPayments),
  getRevenueStats: withSession(getRevenueStats),
};

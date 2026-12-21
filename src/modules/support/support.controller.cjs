'use strict';

const { randomUUID } = require('node:crypto');
const db = require('../../config/db.cjs');
const { scopedQuery } = require('../../config/session.cjs');
const pool = { query: (sql, params) => scopedQuery(db, sql, params) };
const logger = require('../../utils/logger.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');
const { createRateLimiter } = require('../../utils/rateLimit.cjs');

const isGiftCardLimited = createRateLimiter({ windowMs: 15 * 60 * 1000, max: 10, cleanupMs: 30 * 60 * 1000 });
const isFeedbackLimited = createRateLimiter({ windowMs: 15 * 60 * 1000, max: 10, cleanupMs: 30 * 60 * 1000 });
const UUID_RX = /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i;
const EMAIL_RX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function sanitizeInput(str) {
  if (typeof str !== 'string') return '';
  return str.replace(/<[^>]*>?/gm, '').replace(/\0/g, '').trim();
}

function parseOptionalEmail(raw) {
  if (raw === undefined || raw === null || raw === '') return { valid: true, value: null };
  const cleaned = sanitizeInput(raw).toLowerCase();
  if (!cleaned) return { valid: true, value: null };
  if (cleaned.length > 255 || !EMAIL_RX.test(cleaned)) return { valid: false, value: null };
  return { valid: true, value: cleaned };
}

/**
 * POST /api/support/gift-card
 * Public endpoint to submit an Amazon gift card voucher code
 */
async function submitGiftCard(req, res) {
  try {
    const clientIp = req.ip;
    if (isGiftCardLimited(clientIp)) {
      logger.warn('Rate limit exceeded for gift card submission');
      return sendError(res, 'Too many requests. Please try again in a few minutes.', 429);
    }

    const { code, amount, donorEmail, donorName, note } = req.body ?? {};
    const sanitizedCode = sanitizeInput(code).toUpperCase();
    if (!sanitizedCode || sanitizedCode.length < 4 || sanitizedCode.length > 60) {
      return sendError(res, 'Please provide a valid gift card claim code (4-60 characters).', 400);
    }

    const emailCheck = parseOptionalEmail(donorEmail);
    if (!emailCheck.valid) {
      return sendError(res, 'Please provide a valid email address.', 400);
    }

    let parsedAmount = null;
    if (amount !== undefined && amount !== null && amount !== '') {
      const numeric = Number(amount);
      if (!Number.isFinite(numeric) || numeric <= 0 || numeric > 1000000) {
        return sendError(res, 'Please provide a valid gift card amount.', 400);
      }
      parsedAmount = numeric;
    }

    const sanitizedName = donorName ? sanitizeInput(donorName).slice(0, 255) : null;
    const sanitizedNote = note ? sanitizeInput(note).slice(0, 1000) : null;
    const userAgent = (req.headers['user-agent'] || '').slice(0, 255);

    const query = `
      INSERT INTO support_gift_cards (
        code, amount, donor_email, donor_name, note, status, ip_address, user_agent, id
      )
      VALUES ($1, $2, $3, $4, $5, 'pending', $6, $7, $8)
    `;
    const saved = { id: randomUUID(), created_at: new Date() };
    await pool.query(query, [
      sanitizedCode,
      parsedAmount,
      emailCheck.value,
      sanitizedName,
      sanitizedNote,
      typeof clientIp === 'string' ? clientIp.slice(0, 100) : 'unknown',
      userAgent,
      saved.id,
    ]);

    logger.info(`New Amazon Gift Card submitted: ID ${saved.id}`);

    return sendSuccess(res, {
      id: saved.id,
      message: 'Gift card received with heartfelt gratitude! Thank you for supporting free education at BackendStack.',
      createdAt: saved.created_at,
    }, 201);
  } catch (error) {
    logger.error('Error submitting gift card:', error.code || error.name);
    return sendError(res, 'Failed to record gift card submission. Please try again.', 500);
  }
}

/**
 * GET /api/support/gift-cards
 * Admin endpoint to list all submitted gift card vouchers
 */
async function getGiftCards(req, res) {
  try {
    const { status, limit = 50, offset = 0 } = req.query;
    const parsedLimit = Math.min(Math.max(Number.parseInt(limit, 10) || 50, 1), 100);
    const parsedOffset = Math.max(Number.parseInt(offset, 10) || 0, 0);

    let query = `
      SELECT id, code, amount, donor_email, donor_name, note, status, redeemed_at, created_at
      FROM support_gift_cards
    `;
    const values = [];

    if (status && ['pending', 'redeemed', 'invalid'].includes(status)) {
      query += ` WHERE status = $1`;
      values.push(status);
    }

    query += ` ORDER BY created_at DESC LIMIT $${values.length + 1} OFFSET $${values.length + 2}`;
    values.push(parsedLimit, parsedOffset);

    const [listResult, statsResult] = await Promise.all([
      pool.query(query, values),
      pool.query(`
        SELECT 
          COUNT(*)::int AS total,
          COUNT(*) FILTER (WHERE status = 'pending')::int AS pending,
          COUNT(*) FILTER (WHERE status = 'redeemed')::int AS redeemed
        FROM support_gift_cards
      `),
    ]);

    return sendSuccess(res, {
      giftCards: listResult.rows,
      stats: statsResult.rows[0] || { total: 0, pending: 0, redeemed: 0 },
    });
  } catch (error) {
    logger.error('Error retrieving gift cards:', error.code || error.name);
    return sendError(res, 'Failed to fetch gift card submissions.', 500);
  }
}

/**
 * PATCH /api/support/gift-cards/:id
 * Admin endpoint to update voucher status (e.g. mark as 'redeemed')
 */
async function updateGiftCardStatus(req, res) {
  try {
    const { id } = req.params;
    const { status } = req.body ?? {};

    if (!UUID_RX.test(id || '')) {
      return sendError(res, 'Invalid gift card ID.', 400);
    }
    if (!['pending', 'redeemed', 'invalid'].includes(status)) {
      return sendError(res, "Invalid status. Must be 'pending', 'redeemed', or 'invalid'.", 400);
    }

    const query = `
      UPDATE support_gift_cards
      SET 
        status = $1::varchar,
        redeemed_at = CASE WHEN $1::varchar = 'redeemed' THEN CURRENT_TIMESTAMP ELSE NULL END,
        updated_at = CURRENT_TIMESTAMP
      WHERE id = $2::uuid
      RETURNING id, code, status, redeemed_at, updated_at
    `;

    const result = await pool.query(query, [status, id]);
    if (result.rowCount === 0) {
      return sendError(res, 'Gift card submission not found.', 404);
    }

    logger.info(`Gift Card ${id} status updated to: ${status}`);

    return sendSuccess(res, {
      giftCard: result.rows[0],
      message: `Gift card marked as ${status}.`,
    });
  } catch (error) {
    logger.error('Error updating gift card status:', error.code || error.name);
    return sendError(res, 'Failed to update gift card status.', 500);
  }
}

/**
 * POST /api/support/feedback
 * Public endpoint to submit general feedback or course requests
 */
async function submitFeedback(req, res) {
  try {
    if (isFeedbackLimited(req.ip)) {
      return sendError(res, 'Too many requests. Please try again in a few minutes.', 429);
    }

    const { email, feedback, category } = req.body ?? {};
    const sanitizedFeedback = sanitizeInput(feedback);
    if (!sanitizedFeedback || sanitizedFeedback.length < 5 || sanitizedFeedback.length > 2000) {
      return sendError(res, 'Please provide feedback between 5 and 2000 characters.', 400);
    }

    const emailCheck = parseOptionalEmail(email);
    if (!emailCheck.valid) {
      return sendError(res, 'Please provide a valid email address.', 400);
    }

    const sanitizedCategory = category ? sanitizeInput(category).slice(0, 50) : 'general';

    const query = `
      INSERT INTO support_feedback (email, feedback, category, status, id)
      VALUES ($1, $2, $3, 'new', $4)
    `;

    const id = randomUUID();
    await pool.query(query, [emailCheck.value, sanitizedFeedback, sanitizedCategory, id]);
    return sendSuccess(res, {
      id,
      message: 'Feedback received successfully. Thank you for helping BackendStack grow!',
    }, 201);
  } catch (error) {
    logger.error('Error submitting feedback:', error.code || error.name);
    return sendError(res, 'Failed to record feedback.', 500);
  }
}

/**
 * GET /api/support/feedback
 * Admin endpoint to view all feedback and course requests
 */
async function getFeedback(req, res) {
  try {
    const query = `
      SELECT id, email, feedback, category, status, created_at
      FROM support_feedback
      ORDER BY created_at DESC
      LIMIT 100
    `;
    const result = await pool.query(query);
    return sendSuccess(res, { feedback: result.rows });
  } catch (error) {
    logger.error('Error fetching feedback:', error.code || error.name);
    return sendError(res, 'Failed to fetch feedback.', 500);
  }
}

module.exports = {
  submitGiftCard,
  getGiftCards,
  updateGiftCardStatus,
  submitFeedback,
  getFeedback,
};

'use strict';

const pool = require('../../config/db.cjs');
const logger = require('../../utils/logger.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');

// In-memory rate limiting map: ip -> array of timestamps
const rateLimitMap = new Map();
const RATE_LIMIT_WINDOW_MS = 15 * 60 * 1000; // 15 minutes
const MAX_SUBMISSIONS_PER_WINDOW = 10;

function isRateLimited(ip) {
  const now = Date.now();
  const timestamps = rateLimitMap.get(ip) || [];
  // Filter out timestamps older than window
  const recent = timestamps.filter(t => now - t < RATE_LIMIT_WINDOW_MS);
  if (recent.length >= MAX_SUBMISSIONS_PER_WINDOW) {
    rateLimitMap.set(ip, recent);
    return true;
  }
  recent.push(now);
  rateLimitMap.set(ip, recent);
  return false;
}

// Simple periodic cleanup to prevent memory leaks
setInterval(() => {
  const now = Date.now();
  for (const [ip, timestamps] of rateLimitMap.entries()) {
    const recent = timestamps.filter(t => now - t < RATE_LIMIT_WINDOW_MS);
    if (recent.length === 0) {
      rateLimitMap.delete(ip);
    } else {
      rateLimitMap.set(ip, recent);
    }
  }
}, 30 * 60 * 1000);

/**
 * Clean & sanitize text input
 */
function sanitizeInput(str) {
  if (typeof str !== 'string') return '';
  return str.replace(/<[^>]*>?/gm, '').trim();
}

/**
 * POST /api/support/gift-card
 * Public endpoint to submit an Amazon gift card voucher code
 */
async function submitGiftCard(req, res) {
  try {
    const clientIp = req.headers['x-forwarded-for'] || req.socket.remoteAddress || 'unknown';
    
    // Check rate limit
    if (isRateLimited(clientIp)) {
      logger.warn(`Rate limit exceeded for gift card submission from IP: ${clientIp}`);
      return sendError(res, 'Too many requests. Please try again in a few minutes.', 429);
    }

    const { code, amount, donorEmail, donorName, note } = req.body;

    const sanitizedCode = sanitizeInput(code).toUpperCase();
    if (!sanitizedCode || sanitizedCode.length < 4 || sanitizedCode.length > 60) {
      return sendError(res, 'Please provide a valid gift card claim code (4-60 characters).', 400);
    }

    const sanitizedEmail = donorEmail ? sanitizeInput(donorEmail).toLowerCase().slice(0, 255) : null;
    const sanitizedName  = donorName ? sanitizeInput(donorName).slice(0, 255) : null;
    const sanitizedNote  = note ? sanitizeInput(note).slice(0, 1000) : null;
    const parsedAmount   = amount && !isNaN(Number(amount)) ? Number(amount) : null;
    const userAgent      = (req.headers['user-agent'] || '').slice(0, 255);

    // Insert securely into PostgreSQL
    const query = `
      INSERT INTO support_gift_cards (
        code, amount, donor_email, donor_name, note, status, ip_address, user_agent
      )
      VALUES ($1, $2, $3, $4, $5, 'pending', $6, $7)
      RETURNING id, code, status, created_at
    `;
    const values = [
      sanitizedCode,
      parsedAmount,
      sanitizedEmail,
      sanitizedName,
      sanitizedNote,
      typeof clientIp === 'string' ? clientIp.slice(0, 100) : 'unknown',
      userAgent
    ];

    const result = await pool.query(query, values);
    const saved = result.rows[0];

    logger.info(`New Amazon Gift Card submitted: ID ${saved.id}, Code ending with ...${sanitizedCode.slice(-4)}`);

    return sendSuccess(res, {
      id: saved.id,
      message: 'Gift card received with heartfelt gratitude! Thank you for supporting free education at Gnanadhan.',
      createdAt: saved.created_at
    }, 201);
  } catch (error) {
    logger.error('Error submitting gift card:', error);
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
    values.push(Math.min(Number(limit) || 50, 100));
    values.push(Number(offset) || 0);

    const [listResult, statsResult] = await Promise.all([
      pool.query(query, values),
      pool.query(`
        SELECT 
          COUNT(*)::int AS total,
          COUNT(*) FILTER (WHERE status = 'pending')::int AS pending,
          COUNT(*) FILTER (WHERE status = 'redeemed')::int AS redeemed
        FROM support_gift_cards
      `)
    ]);

    return sendSuccess(res, {
      giftCards: listResult.rows,
      stats: statsResult.rows[0] || { total: 0, pending: 0, redeemed: 0 }
    });
  } catch (error) {
    logger.error('Error retrieving gift cards:', error);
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
    const { status } = req.body;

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
      message: `Gift card marked as ${status}.`
    });
  } catch (error) {
    logger.error('Error updating gift card status:', error);
    return sendError(res, 'Failed to update gift card status.', 500);
  }
}

/**
 * POST /api/support/feedback
 * Public endpoint to submit general feedback or course requests
 */
async function submitFeedback(req, res) {
  try {
    const { email, feedback, category } = req.body;

    const sanitizedFeedback = sanitizeInput(feedback);
    if (!sanitizedFeedback || sanitizedFeedback.length < 5) {
      return sendError(res, 'Please provide feedback of at least 5 characters.', 400);
    }

    const sanitizedEmail = email ? sanitizeInput(email).toLowerCase().slice(0, 255) : null;
    const sanitizedCategory = category ? sanitizeInput(category).slice(0, 50) : 'general';

    const query = `
      INSERT INTO support_feedback (email, feedback, category, status)
      VALUES ($1, $2, $3, 'new')
      RETURNING id, email, feedback, category, status, created_at
    `;

    const result = await pool.query(query, [sanitizedEmail, sanitizedFeedback, sanitizedCategory]);
    logger.info(`New Feedback received: ID ${result.rows[0].id}`);

    return sendSuccess(res, {
      id: result.rows[0].id,
      message: 'Feedback received successfully. Thank you for helping Gnanadhan grow!'
    }, 201);
  } catch (error) {
    logger.error('Error submitting feedback:', error);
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
    logger.error('Error fetching feedback:', error);
    return sendError(res, 'Failed to fetch feedback.', 500);
  }
}

module.exports = {
  submitGiftCard,
  getGiftCards,
  updateGiftCardStatus,
  submitFeedback,
  getFeedback
};

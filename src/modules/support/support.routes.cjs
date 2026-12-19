'use strict';

const router = require('express').Router();
const controller = require('./support.controller.cjs');
const authenticate = require('../../middlewares/auth.middleware.cjs');
const { requireAdmin } = require('../../middlewares/admin.middleware.cjs');

router.post('/gift-card', controller.submitGiftCard);
router.post('/feedback', controller.submitFeedback);
router.get('/gift-cards', authenticate, requireAdmin, controller.getGiftCards);
router.patch('/gift-cards/:id', authenticate, requireAdmin, controller.updateGiftCardStatus);
router.get('/feedback', authenticate, requireAdmin, controller.getFeedback);

module.exports = router;

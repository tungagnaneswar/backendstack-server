'use strict';

const router = require('express').Router();
const controller = require('./support.controller.cjs');
const authenticate = require('../../middlewares/auth.middleware.cjs');
const { requirePermission } = require('../../middlewares/admin.middleware.cjs');
const permitted = requirePermission('support');

router.post('/gift-card', controller.submitGiftCard);
router.post('/feedback', controller.submitFeedback);
router.get('/gift-cards', authenticate, permitted, controller.getGiftCards);
router.patch('/gift-cards/:id', authenticate, permitted, controller.updateGiftCardStatus);
router.get('/feedback', authenticate, permitted, controller.getFeedback);

module.exports = router;

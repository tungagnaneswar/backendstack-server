const express = require('express');
const router = express.Router();
const profileController = require('./profile.controller.cjs');
const authMiddleware = require('../../middlewares/auth.middleware.cjs');

router.get('/me', authMiddleware, profileController.getProfile);
router.post('/me/update', authMiddleware, profileController.updateProfile);

module.exports = router;

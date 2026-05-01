const express = require('express');
const router = express.Router();
const authController = require('./auth.controller.cjs');
const authMiddleware = require('../../middlewares/auth.middleware.cjs');

router.post('/login', authController.login);
router.post('/register', authController.register);
router.get('/me', authMiddleware, authController.me);
router.post('/logout', authController.logout);

module.exports = router;

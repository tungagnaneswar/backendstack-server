const express = require('express');
const router = express.Router();
const authController = require('./auth.controller.cjs');
const authMiddleware = require('../../middlewares/auth.middleware.cjs');
const { validateRegister, validateLogin } = require('./auth.validator.cjs');

router.post('/login', validateLogin, authController.login);
router.post('/register', validateRegister, authController.register);
router.post('/refresh', authController.refresh);
router.get('/me', authMiddleware, authController.me);
router.post('/logout', authController.logout);

module.exports = router;

const express = require('express');
const router = express.Router();
const { uploadFile } = require('./upload.service.cjs');
const verifyToken = require('../../middlewares/auth.middleware.cjs');

router.post('/', verifyToken, uploadFile);

module.exports = router;
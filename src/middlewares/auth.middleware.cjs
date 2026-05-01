const jwt = require('jsonwebtoken');
const { sendError } = require('../utils/response.cjs');

function authMiddleware(req, res, next) {
  const token = req.cookies?.token || req.headers.authorization?.split(' ')[1];

  if (!token) {
    return sendError(res, 'Authorization denied. No token provided.', 401);
  }

  try {
    const decoded = jwt.verify(token, process.env.JWT_SECRET);
    req.user = decoded;
    next();
  } catch (error) {
    sendError(res, 'Invalid token.', 401);
  }
}

module.exports = authMiddleware;

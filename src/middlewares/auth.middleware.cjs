const jwt = require('jsonwebtoken');
const { sendError } = require('../utils/response.cjs');

function authMiddleware(req, res, next) {
  // Check cookie first, fallback to Auth header
  const token = req.cookies?.accessToken || (req.headers.authorization?.startsWith('Bearer ') ? req.headers.authorization.split(' ')[1] : null);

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

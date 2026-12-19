const jwt = require('jsonwebtoken');
const { sendError } = require('../utils/response.cjs');

function authMiddleware(req, res, next) {
  // Check cookie first, fallback to Auth header
  const token = req.cookies?.accessToken || (req.headers.authorization?.startsWith('Bearer ') ? req.headers.authorization.split(' ')[1] : null);

  if (!token) {
    return sendError(res, 'Authorization denied. No token provided.', 401);
  }

  if (!process.env.JWT_SECRET) return sendError(res, 'Authentication unavailable.', 503);

  try {
    const decoded = jwt.verify(token, process.env.JWT_SECRET, { algorithms: ['HS256'] });
    if (!decoded.id || decoded.type === 'refresh' || !decoded.exp) {
      return sendError(res, 'Invalid access token.', 401);
    }
    req.user = decoded;
  } catch (error) {
    return sendError(res, 'Invalid token.', 401);
  }
  return next();
}

module.exports = authMiddleware;

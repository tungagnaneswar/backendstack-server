const { sendError } = require('../../utils/response.cjs');

const validateRegister = (req, res, next) => {
  const { name, email, password } = req.body;

  if (!name || typeof name !== 'string' || name.trim().length < 2) {
    return sendError(res, 'Name must be at least 2 characters long', 400);
  }

  if (!email || typeof email !== 'string' || !/^\S+@\S+\.\S+$/.test(email)) {
    return sendError(res, 'Please provide a valid email address', 400);
  }

  if (!password || typeof password !== 'string' || password.length < 6) {
    return sendError(res, 'Password must be at least 6 characters long', 400);
  }

  // Sanitize inputs
  req.body.email = email.toLowerCase().trim();
  req.body.name = name.trim();

  next();
};

const validateLogin = (req, res, next) => {
  const { email, password } = req.body;

  if (!email || typeof email !== 'string') {
    return sendError(res, 'Please provide a valid email address', 400);
  }

  if (!password || typeof password !== 'string') {
    return sendError(res, 'Please provide a password', 400);
  }

  // Sanitize
  req.body.email = email.toLowerCase().trim();

  next();
};

module.exports = {
  validateRegister,
  validateLogin
};

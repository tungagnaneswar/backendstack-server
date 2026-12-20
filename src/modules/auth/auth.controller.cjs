const authService = require('./auth.service.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');
const logger = require('../../utils/logger.cjs');

const isProd = process.env.NODE_ENV === 'production';
const cookieOptions = {
  httpOnly: true,
  secure: isProd,
  sameSite: 'lax',
  maxAge: 7 * 24 * 60 * 60 * 1000, // 7 days
  path: '/',
};
const accessCookieOptions = {
  httpOnly: true,
  secure: isProd,
  sameSite: 'lax',
  maxAge: 15 * 60 * 1000, // 15 mins (match jwt expiry)
  path: '/',
};

function setAuthCookies(res, accessToken, refreshToken) {
  res.cookie('accessToken', accessToken, accessCookieOptions);
  res.cookie('refreshToken', refreshToken, cookieOptions);
}

function clearAuthCookies(res) {
  const { maxAge: _accessMaxAge, ...accessClearOptions } = accessCookieOptions;
  const { maxAge: _refreshMaxAge, ...refreshClearOptions } = cookieOptions;

  res.clearCookie('accessToken', accessClearOptions);
  res.clearCookie('refreshToken', refreshClearOptions);
}

/**
 * Centrally categorize auth & database errors to prevent leaking raw internal credentials or crashing
 */
function handleAuthError(res, error, defaultMessage = 'Authentication failed') {
  if (error.code === '23505') return sendError(res, 'Account already registered.', 409);
  if (error.message === 'Invalid credentials.') return sendError(res, 'Invalid email or password.', 401);
  if (error.name === 'TokenExpiredError' || error.name === 'JsonWebTokenError' || error.message === 'Session expired.') {
    return sendError(res, 'Session expired.', 401);
  }
  logger.error(defaultMessage, error.code || error.name);
  return sendError(res, 'Authentication service unavailable.', 503);
}

async function login(req, res) {
  try {
    const { email, password } = req.body;
    if (!email || !password) {
      return sendError(res, 'Email and password are required.', 400);
    }
    const record = await authService.authenticateUser({ email, password });
    const { accessToken, refreshToken, user } = await authService.generateTokens(record);
    
    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { user });
  } catch (error) {
    handleAuthError(res, error, 'Login failed');
  }
}

async function register(req, res) {
  try {
    const { name, email, password } = req.body;
    if (!name || !email || !password) {
      return sendError(res, 'Name, email, and password are required.', 400);
    }
    const record = await authService.registerUser({ name, email, password });
    const { accessToken, refreshToken, user } = await authService.generateTokens(record);

    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { user }, 201);
  } catch (error) {
    handleAuthError(res, error, 'Registration failed');
  }
}

async function refresh(req, res) {
  try {
    const token = req.cookies?.refreshToken;
    if (!token) {
      return sendError(res, 'No refresh token provided', 401);
    }

    const { accessToken, refreshToken } = await authService.refreshTokens(token);
    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { success: true });
  } catch (error) {
    // A concurrent refresh may already have replaced these cookies.
    handleAuthError(res, error, 'Invalid or expired refresh token');
  }
}

function me(req, res) {
  sendSuccess(res, req.user);
}

async function logout(req, res) {
  clearAuthCookies(res);
  try {
    if (req.cookies?.refreshToken) await authService.revokeRefreshToken(req.cookies.refreshToken);
    sendSuccess(res, { message: 'Logged out successfully' });
  } catch {
    sendError(res, 'Unable to revoke session.', 503);
  }
}

module.exports = {
  login,
  register,
  refresh,
  me,
  logout,
};

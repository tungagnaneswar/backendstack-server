const authService = require('./auth.service.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');
const logger = require('../../utils/logger.cjs');

const isProd = process.env.NODE_ENV === 'production';
const cookieOptions = {
  httpOnly: true,
  secure: isProd,
  sameSite: isProd ? 'none' : 'lax',
  maxAge: 7 * 24 * 60 * 60 * 1000, // 7 days
  path: '/',
};
const accessCookieOptions = {
  httpOnly: true,
  secure: isProd,
  sameSite: isProd ? 'none' : 'lax',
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
function handleAuthError(res, error, defaultMessage = 'Authentication failed', defaultStatus = 400) {
  logger.error(error.message || error);

  // Check if error is related to database connection or Prisma failure
  const isDbError =
    error.code?.startsWith('P1') ||
    error.name === 'PrismaClientInitializationError' ||
    error.name === 'PrismaClientKnownRequestError' ||
    (typeof error.message === 'string' && (
      error.message.includes('database server') ||
      error.message.includes('ECONNREFUSED') ||
      error.message.includes('ETIMEDOUT') ||
      error.message.includes("Can't reach database server")
    ));

  if (isDbError) {
    return sendError(
      res,
      'Database service is temporarily unavailable. Please verify connection or try again shortly.',
      503
    );
  }

  // Business logic errors
  if (error.message === 'Invalid credentials.') {
    return sendError(res, 'Invalid email or password.', 401);
  }

  if (error.message === 'User with this email already exists.') {
    return sendError(res, 'An account with this email already exists.', 409);
  }

  return sendError(res, error.message || defaultMessage, defaultStatus);
}

async function login(req, res) {
  try {
    const { email, password } = req.body;
    if (!email || !password) {
      return sendError(res, 'Email and password are required.', 400);
    }
    const user = await authService.authenticateUser({ email, password });
    const { accessToken, refreshToken } = await authService.generateTokens(user);
    
    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name, role: user.role } });
  } catch (error) {
    handleAuthError(res, error, 'Login failed', 401);
  }
}

async function register(req, res) {
  try {
    const { name, email, password } = req.body;
    if (!name || !email || !password) {
      return sendError(res, 'Name, email, and password are required.', 400);
    }
    const user = await authService.registerUser({ name, email, password });
    const { accessToken, refreshToken } = await authService.generateTokens(user);

    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name, role: user.role } }, 201);
  } catch (error) {
    handleAuthError(res, error, 'Registration failed', 400);
  }
}

async function refresh(req, res) {
  try {
    const token = req.cookies?.refreshToken;
    if (!token) {
      return sendError(res, 'No refresh token provided', 401);
    }

    const decoded = authService.verifyRefreshToken(token);
    
    const dbToken = await authService.findRefreshToken(token);
    if (!dbToken) {
      throw new Error('Refresh token not found in database or revoked');
    }

    const user = await authService.getUserById(decoded.id);
    if (!user) {
      return sendError(res, 'User not found', 404);
    }

    await authService.revokeRefreshToken(token);

    // Refresh Token Rotation: issue a new pair
    const { accessToken, refreshToken } = await authService.generateTokens(user);
    
    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { success: true });
  } catch (error) {
    // If refresh fails (expired or invalid), clear the cookie to force logout
    clearAuthCookies(res);
    handleAuthError(res, error, 'Invalid or expired refresh token', 401);
  }
}

async function me(req, res) {
  try {
    const user = await authService.getUserById(req.user.id);
    if (!user) {
      return sendError(res, 'User not found', 404);
    }
    sendSuccess(res, user);
  } catch (error) {
    handleAuthError(res, error, 'Failed to fetch current user', 500);
  }
}

async function logout(req, res) {
  const token = req.cookies?.refreshToken;
  if (token) {
    await authService.revokeRefreshToken(token);
  }
  clearAuthCookies(res);
  sendSuccess(res, { message: 'Logged out successfully' });
}

module.exports = {
  login,
  register,
  refresh,
  me,
  logout,
};

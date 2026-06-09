const authService = require('./auth.service.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');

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

async function login(req, res) {
  try {
    const { email, password } = req.body;
    const user = await authService.authenticateUser({ email, password });
    const { accessToken, refreshToken } = await authService.generateTokens(user);
    
    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name, role: user.role } });
  } catch (error) {
    sendError(res, error.message, 401);
  }
}

async function register(req, res) {
  try {
    const { name, email, password } = req.body;
    const user = await authService.registerUser({ name, email, password });
    const { accessToken, refreshToken } = await authService.generateTokens(user);

    setAuthCookies(res, accessToken, refreshToken);

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name, role: user.role } }, 201);
  } catch (error) {
    sendError(res, error.message);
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
    sendError(res, 'Invalid or expired refresh token', 401);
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
    sendError(res, error.message);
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

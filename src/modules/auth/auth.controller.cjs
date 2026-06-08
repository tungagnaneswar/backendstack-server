const authService = require('./auth.service.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');

const isProd = process.env.NODE_ENV === 'production';
const cookieOptions = {
  httpOnly: true,
  secure: isProd,
  sameSite: isProd ? 'strict' : 'lax',
  maxAge: 7 * 24 * 60 * 60 * 1000, // 7 days
  path: '/',
};

async function login(req, res) {
  try {
    const { email, password } = req.body;
    const user = await authService.authenticateUser({ email, password });
    const { accessToken, refreshToken } = authService.generateTokens(user);
    
    res.cookie('refreshToken', refreshToken, cookieOptions);

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name, role: user.role }, accessToken });
  } catch (error) {
    sendError(res, error.message, 401);
  }
}

async function register(req, res) {
  try {
    const { name, email, password } = req.body;
    const user = await authService.registerUser({ name, email, password });
    const { accessToken, refreshToken } = authService.generateTokens(user);

    res.cookie('refreshToken', refreshToken, cookieOptions);

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name, role: user.role }, accessToken }, 201);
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
    const user = await authService.getUserById(decoded.id);
    if (!user) {
      return sendError(res, 'User not found', 404);
    }

    // Refresh Token Rotation: issue a new pair
    const { accessToken, refreshToken } = authService.generateTokens(user);
    res.cookie('refreshToken', refreshToken, cookieOptions);

    sendSuccess(res, { accessToken });
  } catch (error) {
    // If refresh fails (expired or invalid), clear the cookie to force logout
    res.clearCookie('refreshToken', cookieOptions);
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
  res.clearCookie('refreshToken', cookieOptions);
  sendSuccess(res, { message: 'Logged out successfully' });
}

module.exports = {
  login,
  register,
  refresh,
  me,
  logout,
};

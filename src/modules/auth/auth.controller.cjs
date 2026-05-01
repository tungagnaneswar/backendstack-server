const authService = require('./auth.service.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');

async function login(req, res) {
  try {
    const { email, password } = req.body;
    const user = await authService.authenticateUser({ email, password });
    const token = authService.generateToken(user);
    
    // Set cookie for session (optional, depending on how you want to handle it)
    res.cookie('token', token, {
      httpOnly: true,
      secure: process.env.NODE_ENV === 'production',
      maxAge: 7 * 24 * 60 * 60 * 1000, // 7 days
      path: '/',
    });

    sendSuccess(res, { user: { id: user.id, email: user.email, name: user.name }, token });
  } catch (error) {
    sendError(res, error.message, 401);
  }
}

async function register(req, res) {
  try {
    const { name, email, password } = req.body;
    const user = await authService.registerUser({ name, email, password });
    const token = authService.generateToken(user);

    res.cookie('token', token, {
      httpOnly: true,
      secure: process.env.NODE_ENV === 'production',
      maxAge: 7 * 24 * 60 * 60 * 1000, // 7 days
      path: '/',
    });

    sendSuccess(res, { user, token }, 201);
  } catch (error) {
    sendError(res, error.message);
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
  res.clearCookie('token');
  sendSuccess(res, { message: 'Logged out successfully' });
}

module.exports = {
  login,
  register,
  me,
  logout,
};

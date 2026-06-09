'use strict';

const bcrypt = require('bcryptjs');
const jwt    = require('jsonwebtoken');
const crypto = require('crypto');
const prisma = require('../../config/prisma.cjs');

// Helper to hash refresh tokens before storing them
function hashToken(token) {
  return crypto.createHash('sha256').update(token).digest('hex');
}

// ── Queries ──────────────────────────────────────────────────────────────────

async function getUserByEmail(email) {
  const user = await prisma.users.findUnique({
    where: { email },
    select: {
      id: true,
      name: true,
      email: true,
      password: true,
      role: true,
    },
  });
  return user;
}

async function getUserById(id) {
  const user = await prisma.users.findUnique({
    where: { id },
    select: {
      id: true,
      name: true,
      email: true,
      role: true,
      created_at: true,
    },
  });
  return user;
}

async function createUser(email, passwordHash, name) {
  const user = await prisma.users.create({
    data: {
      name,
      email,
      password: passwordHash,
    },
    select: {
      id: true,
      name: true,
      email: true,
      role: true,
      created_at: true,
    },
  });
  return user;
}

// ── Business logic ────────────────────────────────────────────────────────────

async function authenticateUser({ email, password }) {
  const user = await getUserByEmail(email);
  if (!user) throw new Error('Invalid credentials.');

  const passwordMatch = await bcrypt.compare(password, user.password);
  if (!passwordMatch) throw new Error('Invalid credentials.');

  return user;
}

async function registerUser({ name, email, password }) {
  const existing = await getUserByEmail(email);
  if (existing) throw new Error('User with this email already exists.');

  const salt         = await bcrypt.genSalt(10);
  const passwordHash = await bcrypt.hash(password, salt);

  return createUser(email, passwordHash, name);
}

async function storeRefreshToken(userId, refreshToken, expiresInDays = 7) {
  const expiresAt = new Date();
  expiresAt.setDate(expiresAt.getDate() + expiresInDays);

  const hashedToken = hashToken(refreshToken);

  await prisma.user_tokens.create({
    data: {
      user_id: userId,
      refresh_token: hashedToken,
      expires_at: expiresAt,
    },
  });
}

async function revokeRefreshToken(refreshToken) {
  const hashedToken = hashToken(refreshToken);
  await prisma.user_tokens.delete({
    where: { refresh_token: hashedToken },
  }).catch(() => {
    // Ignore if not found
  });
}

async function findRefreshToken(refreshToken) {
  const hashedToken = hashToken(refreshToken);
  return prisma.user_tokens.findUnique({
    where: { refresh_token: hashedToken },
  });
}

async function cleanupExpiredTokens() {
  await prisma.user_tokens.deleteMany({
    where: { expires_at: { lt: new Date() } },
  }).catch(() => {});
}

async function generateTokens(user) {
  const payload = { id: user.id, email: user.email, role: user.role };
  
  const accessToken = jwt.sign(
    payload,
    process.env.JWT_SECRET,
    { expiresIn: process.env.JWT_EXPIRES_IN || '15m' }
  );

  const refreshTokenSecret = process.env.JWT_REFRESH_SECRET || process.env.JWT_SECRET;
  const refreshToken = jwt.sign(
    { ...payload, type: 'refresh' },
    refreshTokenSecret,
    { expiresIn: '7d' }
  );

  await storeRefreshToken(user.id, refreshToken, 7);
  
  // Cleanup expired tokens asynchronously without awaiting
  cleanupExpiredTokens();

  return { accessToken, refreshToken };
}

function verifyRefreshToken(token) {
  const refreshTokenSecret = process.env.JWT_REFRESH_SECRET || process.env.JWT_SECRET;
  const decoded = jwt.verify(token, refreshTokenSecret);
  if (decoded.type !== 'refresh') {
    throw new Error('Invalid token type');
  }
  return decoded;
}

module.exports = {
  getUserByEmail,
  getUserById,
  authenticateUser,
  registerUser,
  generateTokens,
  verifyRefreshToken,
  revokeRefreshToken,
  findRefreshToken,
};

const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const db = require('../../config/db.cjs');

async function getUserByEmail(email) {
  const res = await db.query('SELECT * FROM users WHERE email = $1', [email]);
  return res.rows[0];
}

async function getUserById(id) {
  const res = await db.query('SELECT id, name, email FROM users WHERE id = $1', [id]);
  return res.rows[0];
}

async function createUser(email, passwordHash, name) {
  const res = await db.query(
    'INSERT INTO users (email, password, name) VALUES ($1, $2, $3) RETURNING id, email, name',
    [email, passwordHash, name]
  );
  return res.rows[0];
}

async function authenticateUser({ email, password }) {
  const user = await getUserByEmail(email);
  if (!user) {
    throw new Error('Invalid credentials.');
  }

  const passwordMatch = await bcrypt.compare(password, user.password);
  if (!passwordMatch) {
    throw new Error('Invalid credentials.');
  }

  return user;
}

async function registerUser({ name, email, password }) {
  const existingUser = await getUserByEmail(email);
  if (existingUser) {
    throw new Error('User with this email already exists.');
  }

  const salt = await bcrypt.genSalt(10);
  const passwordHash = await bcrypt.hash(password, salt);

  const newUser = await createUser(email, passwordHash, name);
  return newUser;
}

function generateToken(user) {
  return jwt.sign({ id: user.id, email: user.email }, process.env.JWT_SECRET, {
    expiresIn: process.env.JWT_EXPIRES_IN || '7d',
  });
}

module.exports = {
  getUserByEmail,
  getUserById,
  authenticateUser,
  registerUser,
  generateToken,
};

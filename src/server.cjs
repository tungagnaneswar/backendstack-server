const dotenv = require('dotenv');
dotenv.config();

const express = require('express');
const cors = require('cors');
const cookieParser = require('cookie-parser');
const authRoutes = require('./modules/auth/auth.routes.cjs');
const errorMiddleware = require('./middlewares/error.middleware.cjs');
const logger = require('./utils/logger.cjs');

if (!process.env.JWT_SECRET) {
  logger.warn('JWT_SECRET is not defined in environment variables.');
}

const app = express();
const PORT = process.env.PORT || 5000;

// Middleware
app.use(cors({
  origin: process.env.CLIENT_URL || 'http://localhost:3000',
  credentials: true,
}));
app.use(express.json());
app.use(cookieParser());

// Routes
app.use('/api/auth', authRoutes);

// Basic Route
app.get('/', (req, res) => {
  res.json({ message: 'Welcome to Gnanadhan API' });
});

// Error handling
app.use(errorMiddleware);

// Start server
app.listen(PORT, () => {
  logger.info(`Server is running on port ${PORT}`);
});

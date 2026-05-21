const dotenv = require('dotenv');
dotenv.config();

const express = require('express');
const cors = require('cors');
const cookieParser = require('cookie-parser');

const authRoutes    = require('./modules/auth/auth.routes.cjs');
const courseRoutes  = require('./modules/course/course.routes.cjs');
const paymentRoutes = require('./modules/payment/payment.routes.cjs');
const userRoutes    = require('./modules/user/user.routes.cjs');
const resumeRoutes  = require('./modules/resume/suggestRoute.cjs');
const interviewRoutes = require('./modules/interview/interview.routes.cjs');

const errorMiddleware = require('./middlewares/error.middleware.cjs');
const logger = require('./utils/logger.cjs');

if (!process.env.JWT_SECRET) {
  logger.warn('JWT_SECRET is not defined in environment variables.');
}
if (!process.env.RAZORPAY_KEY_ID || !process.env.RAZORPAY_KEY_SECRET) {
  logger.warn('Razorpay credentials are not configured. Payment routes will return 503.');
}

const app = express();
const PORT = process.env.PORT || 5000;

// CORS
app.use(cors({
  origin: process.env.CLIENT_URL || 'http://localhost:3000',
  credentials: true,
}));

// Raw body capture for Razorpay webhook signature verification
// Must come BEFORE express.json() so the raw buffer is available.
app.use((req, res, next) => {
  if (req.path === '/api/payments/webhook') {
    let data = '';
    req.setEncoding('utf8');
    req.on('data', (chunk) => { data += chunk; });
    req.on('end', () => {
      req.rawBody = data;
      try { req.body = JSON.parse(data); } catch (_) { req.body = {}; }
      next();
    });
  } else {
    next();
  }
});

// Standard middleware
app.use(express.json());
app.use(cookieParser());

// Routes
app.use('/api/auth',     authRoutes);
app.use('/api/courses',  courseRoutes);
app.use('/api/payments', paymentRoutes);
app.use('/api/users',    userRoutes);
app.use('/api/resume',   resumeRoutes);
app.use('/api/interview', interviewRoutes);

// Health check
app.get('/', (req, res) => {
  res.json({ message: 'Welcome to Gnanadhan API', status: 'ok' });
});

// Error handling
app.use(errorMiddleware);

// Start
app.listen(PORT, () => {
  logger.info(`Server is running on port ${PORT}`);
});

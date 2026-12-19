const dotenv = require('dotenv');
dotenv.config();

const express = require('express');
const cors = require('cors');
const cookieParser = require('cookie-parser');
const { configureProxy } = require('./config/proxy.cjs');

const authRoutes    = require('./modules/auth/auth.routes.cjs');
const catalogRoutes = require('./modules/catalog/catalog.routes.cjs');
const courseRoutes  = require('./modules/course/course.routes.cjs');
const paymentRoutes = require('./modules/payment/payment.routes.cjs');
const userRoutes = require('./modules/user/user.routes.cjs');
const profileRoutes = require('./modules/profile/profile.routes.cjs');
const resumeRoutes  = require('./modules/resume/suggestRoute.cjs');
const interviewRoutes = require('./modules/interview/interview.routes.cjs');
const supportRoutes = require('./modules/support/support.routes.cjs');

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
const listenHost = configureProxy(app, process.env.BEHIND_NGINX);
app.disable('x-powered-by');

// CORS
const allowedOrigins = process.env.CLIENT_URL 
  ? process.env.CLIENT_URL.split(',').map(url => url.trim()) 
  : ['http://localhost:3000'];

app.use(cors({
  origin: function (origin, callback) {
    // Allow requests with no origin (like mobile apps or curl requests)
    if (!origin) return callback(null, true);
    
    if (allowedOrigins.indexOf(origin) !== -1) {
      callback(null, true);
    } else {
      callback(new Error('Not allowed by CORS'));
    }
  },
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
app.use('/api/learning', require('./modules/learning/learning.routes.cjs').routes(require('./config/db.cjs')));
app.use('/api/catalog',  catalogRoutes);
app.use('/api/courses',  courseRoutes);
app.use('/api/payments', paymentRoutes);
app.use('/api/users',    userRoutes);
app.use('/api/profile',  profileRoutes);
app.use('/api/resume',   resumeRoutes);
app.use('/api/interview', interviewRoutes);
app.use('/api/support',   supportRoutes);

// Health check
app.get('/', (req, res) => {
  res.json({ message: 'Welcome to the BackendStack API', status: 'ok' });
});

// Error handling
app.use(errorMiddleware);

// Start
app.listen(PORT, listenHost, () => {
  logger.info(`Server is running on port ${PORT}`);
});

const dotenv = require('dotenv');
dotenv.config();

// Treat example values copied from older templates as missing credentials.
for (const name of ['JWT_SECRET','JWT_REFRESH_SECRET','RAZORPAY_KEY_ID','RAZORPAY_KEY_SECRET',
  'RAZORPAY_WEBHOOK_SECRET','GEMINI_API_KEY','AWS_ACCESS_KEY_ID','AWS_SECRET_ACCESS_KEY']) {
  if (/your_|_here$|_example$|_placeholder$/i.test(process.env[name] || '')) delete process.env[name];
}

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

const { JWT_SECRET, JWT_REFRESH_SECRET } = process.env;
if (!JWT_SECRET || !JWT_REFRESH_SECRET || JWT_SECRET === JWT_REFRESH_SECRET ||
    Buffer.byteLength(JWT_SECRET) < 32 || Buffer.byteLength(JWT_REFRESH_SECRET) < 32) {
  throw new Error('Configure independent JWT signing secrets of at least 32 bytes each.');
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
      callback(Object.assign(new Error('Origin denied'), { statusCode: 403 }));
    }
  },
  credentials: true,
}));

// Reject cross-site browser writes even when an Origin header is absent.
app.use((req, res, next) => {
  res.set('X-Content-Type-Options', 'nosniff');
  res.set('X-Frame-Options', 'DENY');
  res.set('Referrer-Policy', 'strict-origin-when-cross-origin');
  if (!['GET','HEAD','OPTIONS'].includes(req.method) && req.get('Sec-Fetch-Site') === 'cross-site') {
    return res.sendStatus(403);
  }
  return next();
});
app.use(express.json({
  limit: '128kb',
  verify(req, res, buffer) {
    if (req.path === '/api/payments/webhook') req.rawBody = buffer;
  },
}));
app.use(cookieParser());
app.use('/api/auth', (req, res, next) => {
  res.set('Cache-Control', 'private, no-store');
  next();
});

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

// Refuse owner credentials and incomplete migrations before accepting traffic.
const pool = require('./config/db.cjs');
const credentials = require('./config/auth-db.cjs');
const { verifyRuntime, verifyAuth } = require('./config/postgres.cjs');
Promise.all([verifyRuntime(pool),verifyAuth(credentials)]).then(() => {
  app.listen(PORT, listenHost, () => logger.info('BackendStack API listening on port', PORT));
}).catch(async error => {
  logger.error('Database security check failed', error.code || error.name);
  process.exitCode = 1;
  await Promise.all([pool.end(),credentials.end()]);
});

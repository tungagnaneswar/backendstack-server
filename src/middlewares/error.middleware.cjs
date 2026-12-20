const { sendError } = require('../utils/response.cjs');
const logger = require('../utils/logger.cjs');

function errorMiddleware(err, req, res, next) {
  logger.error(err.code || err.name);

  const isDbError =
    err.code?.startsWith('P1') ||
    err.name === 'PrismaClientInitializationError' ||
    err.name === 'PrismaClientRustPanicError' ||
    (typeof err.message === 'string' && (
      err.message.includes('database server') ||
      err.message.includes('ECONNREFUSED') ||
      err.message.includes('ETIMEDOUT')
    ));

  if (isDbError) {
    return sendError(
      res,
      'Database service is temporarily unavailable. Please try again shortly.',
      503
    );
  }

  const statusCode = err.statusCode || 500;
  const message = statusCode >= 500 ? 'Internal server error.' : 'Request rejected.';

  sendError(res, message, statusCode);
}

module.exports = errorMiddleware;

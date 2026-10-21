const { sendError } = require('../utils/response.cjs');
const logger = require('../utils/logger.cjs');

function errorMiddleware(err, req, res, next) {
  logger.error(err.stack || err);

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
  const message = err.message || 'Internal Server Error';

  sendError(res, message, statusCode);
}

module.exports = errorMiddleware;

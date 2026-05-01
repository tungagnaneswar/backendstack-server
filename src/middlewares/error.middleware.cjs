const { sendError } = require('../utils/response.cjs');
const logger = require('../utils/logger.cjs');

function errorMiddleware(err, req, res, next) {
  logger.error(err.stack);

  const statusCode = err.statusCode || 500;
  const message = err.message || 'Internal Server Error';

  sendError(res, message, statusCode);
}

module.exports = errorMiddleware;

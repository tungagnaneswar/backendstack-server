'use strict';
// This pool may call the four credential functions only. Never pass it to
// a controller, a general SQL helper, or Prisma.
const { databasePool } = require('./postgres.cjs');
module.exports = databasePool(process.env.AUTH_DATABASE_URL);

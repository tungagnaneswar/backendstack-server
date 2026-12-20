'use strict';
const { databasePool } = require('./postgres.cjs');
module.exports = databasePool(process.env.DATABASE_URL);

'use strict';
require('dotenv').config({ path: '.env.migration.local', quiet: true });
const { databasePool } = require('./postgres.cjs');
module.exports = databasePool(process.env.MIGRATION_DATABASE_URL);

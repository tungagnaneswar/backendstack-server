'use strict';
require('dotenv').config({ path: ['.env', '.env.migration.local'], quiet: true });
const { databasePool } = require('./postgres.cjs');
module.exports = databasePool('migration');

'use strict';
const { databasePool } = require('./postgres.cjs');
module.exports = databasePool('runtime');

const { Pool } = require('pg');

const rawConnectionString = process.env.DATABASE_URL;

if (!rawConnectionString) {
  console.error('CRITICAL ERROR: DATABASE_URL is not defined in environment variables.');
  process.exit(1);
}

// Strip surrounding quotes and unsupported sslmode query param
const connectionString = rawConnectionString
  .replace(/^"|"$/g, '')
  .replace('?sslmode=require', '');

const pool = new Pool({
  connectionString,
  ssl: { rejectUnauthorized: false },
});

pool.on('error', (err) => {
  console.error('Unexpected PostgreSQL pool error:', err);
});

module.exports = pool;

require('dotenv').config();
const pool = require('./src/config/db.cjs');

async function inspect() {
  try {
    // Check existing tables
    const tables = await pool.query(`
      SELECT table_name FROM information_schema.tables
      WHERE table_schema = 'public'
      ORDER BY table_name
    `);
    console.log('TABLES:', tables.rows.map(r => r.table_name));

    // Check users table columns
    const cols = await pool.query(`
      SELECT column_name, data_type, column_default, is_nullable
      FROM information_schema.columns
      WHERE table_name = 'users'
      ORDER BY ordinal_position
    `);
    console.log('USERS COLUMNS:', JSON.stringify(cols.rows, null, 2));
  } catch(e) {
    console.error(e.message);
  } finally {
    await pool.end();
  }
}

inspect();

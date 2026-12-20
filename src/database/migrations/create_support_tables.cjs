require('dotenv').config();
const pool = require('../../config/migrations.cjs');

async function migrate() {
  try {
    console.log('Running support tables migration...');
    
    await pool.query(`
      CREATE TABLE IF NOT EXISTS support_gift_cards (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        code VARCHAR(100) NOT NULL,
        amount DECIMAL(10, 2) DEFAULT NULL,
        donor_email VARCHAR(255) DEFAULT NULL,
        donor_name VARCHAR(255) DEFAULT NULL,
        note TEXT DEFAULT NULL,
        status VARCHAR(50) DEFAULT 'pending',
        ip_address VARCHAR(100) DEFAULT NULL,
        user_agent TEXT DEFAULT NULL,
        redeemed_at TIMESTAMPTZ DEFAULT NULL,
        created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
        updated_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
      );

      CREATE INDEX IF NOT EXISTS idx_support_gift_cards_status ON support_gift_cards(status);
      CREATE INDEX IF NOT EXISTS idx_support_gift_cards_created ON support_gift_cards(created_at DESC);

      CREATE TABLE IF NOT EXISTS support_feedback (
        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
        email VARCHAR(255) DEFAULT NULL,
        feedback TEXT NOT NULL,
        category VARCHAR(50) DEFAULT 'general',
        status VARCHAR(50) DEFAULT 'new',
        created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
      );

      CREATE INDEX IF NOT EXISTS idx_support_feedback_created ON support_feedback(created_at DESC);
    `);

    console.log('Successfully created support_gift_cards and support_feedback tables!');
  } catch (err) {
    console.error('Migration error:', err);
    process.exit(1);
  } finally {
    await pool.end();
  }
}

migrate();

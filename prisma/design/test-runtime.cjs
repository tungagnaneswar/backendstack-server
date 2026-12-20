'use strict';

// PGlite owns one connection. Run sequential HTTP checks with the same
// transaction and restricted role used by the deployed server.
function testRuntime(db, credentials = false) {
  return {
    async connect() {
      return {
        async query(sql, args) {
          if (sql === 'BEGIN') return db.exec('BEGIN; SET LOCAL ROLE backendstack_app');
          return db.query(sql, args);
        },
        release() {},
      };
    },
    async query(sql, args) {
      return db.transaction(async tx => {
        await tx.exec(credentials ? 'SET LOCAL ROLE backendstack_auth' : 'SET LOCAL ROLE backendstack_app');
        return tx.query(sql, args);
      });
    },
  };
}
module.exports = { testRuntime };

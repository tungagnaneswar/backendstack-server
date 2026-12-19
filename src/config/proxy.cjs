'use strict';

// This deployment has one NGINX process on the same host as Express.
// Keep the listener and trust policy together so they cannot drift apart.
function configureProxy(app, enabled = 'false') {
  if (enabled === 'false') return undefined; // Keep standalone hosting unchanged.
  if (enabled !== 'true') throw new Error('BEHIND_NGINX must be true or false');

  const loopback = '127.0.0.1';
  app.set('trust proxy', (address, hop) => hop === 0 && address === loopback);
  return loopback;
}

module.exports = { configureProxy };

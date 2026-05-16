const log4js = require('log4js');

log4js.configure({
  appenders: {
    file: {
      type: 'dateFile',
      filename: 'logs/app',
      pattern: '-yyyy-MM-dd.log',
      alwaysIncludePattern: true,
    },
    console: {
      type: 'console',
    },
  },
  categories: {
    default: { appenders: ['console', 'file'], level: 'info' },
  },
});

const logger = log4js.getLogger('default');

module.exports = logger;

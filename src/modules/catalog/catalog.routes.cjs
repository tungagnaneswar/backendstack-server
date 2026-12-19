const router = require('express').Router();
const db = require('../../config/db.cjs');
const { sendSuccess, sendError } = require('../../utils/response.cjs');
const logger = require('../../utils/logger.cjs');
const content = require('./catalog.cjs').catalog(db);

function read(path, query) {
  router.get(path, async (req, res) => {
    try {
      const data = await query(req.params);
      if (data === undefined) return sendError(res, 'Content not found.', 404);
      return sendSuccess(res, data);
    } catch (error) {
      logger.error('Catalog read failed for ' + path + ' (' + error.code + ')');
      return sendError(res, 'Content is temporarily unavailable.', 503);
    }
  });
}

read('/courses', content.courses);
read('/courses/:course/:lesson', p => content.lesson(p.course, p.lesson));
read('/tracks', content.tracks);
read('/practice', content.practice);
read('/practice/:track/:id', p => content.problem(p.track, p.id));
read('/articles', content.articles);
read('/articles/:slug', p => content.article(p.slug));
read('/jobs', content.jobs);
read('/resources', content.resources);
read('/interview-questions', content.questions);
read('/voice-questions', content.voiceQuestions);

module.exports = router;

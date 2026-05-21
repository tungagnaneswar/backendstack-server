const express = require('express');
const router = express.Router();
const interviewController = require('./interview.controller.cjs');

// POST /api/interview/generate-questions
router.post('/generate-questions', interviewController.generateQuestions);

// POST /api/interview/evaluate-answer
router.post('/evaluate-answer', interviewController.evaluateAnswer);

module.exports = router;

'use strict';

const logger = require('../../utils/logger.cjs');
const { createRateLimiter } = require('../../utils/rateLimit.cjs');
const { generateJsonText } = require('../../utils/gemini.cjs');

const isRateLimited = createRateLimiter({ windowMs: 60000, max: 20 });

function cleanText(value, fallback, maxLen = 120) {
  if (typeof value !== 'string') return fallback;
  const trimmed = value.replace(/[\r\n\0]+/g, ' ').trim().slice(0, maxLen);
  return trimmed || fallback;
}

function buildGenerateQuestionsPrompt(body) {
  const role = cleanText(body?.role, 'software engineer', 100);
  const industry = cleanText(body?.industry, 'technology', 100);
  const difficulty = cleanText(body?.difficulty, 'mid-level', 40);
  const parsedCount = Number(body?.count);
  const count = Number.isInteger(parsedCount) ? Math.min(Math.max(parsedCount, 1), 10) : 5;
  return `Generate ${count} typical interview questions for a ${difficulty} ${role} in the ${industry} industry. Return ONLY a JSON array of strings, where each string is a question. Do not include markdown formatting or explanations.`;
}

function buildEvaluateAnswerPrompt(body) {
  const role = cleanText(body?.role, 'professional', 100);
  const question = body.question.trim().slice(0, 2000);
  const answer = body.answer.trim().slice(0, 12000);
  return `Act as an expert interviewer for a ${role} role.
The user was asked this question: "${question}"
The user provided this answer: "${answer}"

Provide constructive feedback on the answer. Return ONLY a JSON object with two fields:
- "score": a number from 1 to 10 evaluating the answer.
- "feedback": a short paragraph (2-4 sentences) explaining what was good and how to improve.
Do not include markdown formatting or explanations.`;
}

function parseJsonPayload(text, pattern) {
  try {
    return JSON.parse(text);
  } catch {
    const match = text.match(pattern);
    if (!match) return null;
    try {
      return JSON.parse(match[0]);
    } catch {
      return null;
    }
  }
}

exports.generateQuestions = async (req, res) => {
  try {
    if (isRateLimited(req.ip)) {
      return res.status(429).json({ error: 'Too many requests. Please try again in a minute.' });
    }

    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      return res.status(503).json({ error: 'AI service not configured' });
    }

    const body = req.body && typeof req.body === 'object' ? req.body : {};
    const prompt = buildGenerateQuestionsPrompt(body);
    let text;
    try {
      text = await generateJsonText(prompt, { apiKey });
    } catch (err) {
      logger.error('Gemini API error:', err.statusCode || err.name);
      logger.warn('Returning fallback questions due to upstream AI error.');
      const role = cleanText(body.role, 'Software Engineer', 80);
      const industry = cleanText(body.industry, 'Technology', 80);
      return res.json({
        questions: [
          `Can you explain a time you had to overcome a technical challenge as a ${role}?`,
          `How do you keep up with industry trends in ${industry}?`,
          'Describe a project where you had to lead a team or take initiative.',
        ],
      });
    }

    if (!text) return res.status(503).json({ error: 'Empty AI response' });

    const parsed = parseJsonPayload(text, /\[[\s\S]*\]/);
    if (!Array.isArray(parsed)) {
      return res.status(503).json({ error: 'Could not parse AI response' });
    }
    const questions = parsed.filter(q => typeof q === 'string' && q.trim().length > 0);
    return res.json({ questions });
  } catch (err) {
    logger.error('Generate questions error:', err.name);
    return res.status(500).json({ error: 'Internal server error' });
  }
};

exports.evaluateAnswer = async (req, res) => {
  try {
    if (isRateLimited(req.ip)) {
      return res.status(429).json({ error: 'Too many requests. Please try again in a minute.' });
    }

    const { question, answer } = req.body ?? {};
    if (typeof question !== 'string' || !question.trim() || typeof answer !== 'string' || !answer.trim()) {
      return res.status(400).json({ error: "Both 'question' and 'answer' are required." });
    }
    if (question.length > 2000 || answer.length > 12000) {
      return res.status(400).json({ error: 'Question or answer exceeds allowed length.' });
    }

    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      return res.status(503).json({ error: 'AI service not configured' });
    }

    const prompt = buildEvaluateAnswerPrompt(req.body);
    let text;
    try {
      text = await generateJsonText(prompt, { apiKey });
    } catch (err) {
      logger.error('Gemini API error:', err.statusCode || err.name);
      logger.warn('Returning fallback evaluation due to upstream AI error.');
      return res.json({
        evaluation: {
          score: 7,
          feedback: 'This is a solid start! You mentioned relevant points, but try to structure your answer using the STAR method (Situation, Task, Action, Result) to provide more concrete evidence of your impact.',
        },
      });
    }

    if (!text) return res.status(503).json({ error: 'Empty AI response' });

    const evaluation = parseJsonPayload(text, /\{[\s\S]*\}/);
    if (!evaluation || typeof evaluation !== 'object' || Array.isArray(evaluation)) {
      return res.status(503).json({ error: 'Could not parse AI response' });
    }

    return res.json({ evaluation });
  } catch (err) {
    logger.error('Evaluate answer error:', err.name);
    return res.status(500).json({ error: 'Internal server error' });
  }
};

'use strict';

/* ═══════ Resume AI Suggestions Route ═══════ */
const express = require('express');
const router = express.Router();
const logger = require('../../utils/logger.cjs');
const { createRateLimiter } = require('../../utils/rateLimit.cjs');
const { generateJsonText } = require('../../utils/gemini.cjs');

/**
 * POST /api/resume/suggest
 * Body: { type: "summary" | "bullet" | "skills" | "project-description" | "coursework", ...context }
 * Returns: { suggestions: string[] }
 */

const isRateLimited = createRateLimiter({ windowMs: 60000, max: 20 });

function cleanString(value, fallback, maxLen = 120) {
  if (typeof value !== 'string') return fallback;
  const trimmed = value.replace(/[\r\n\0]+/g, ' ').trim().slice(0, maxLen);
  return trimmed || fallback;
}

function cleanSkills(value) {
  if (!Array.isArray(value)) return [];
  return value
    .filter(item => typeof item === 'string' && item.trim().length > 0)
    .slice(0, 30)
    .map(item => item.replace(/[\r\n\0]+/g, ' ').trim().slice(0, 60));
}

function buildPrompt(body) {
  const type = body?.type;
  const role = cleanString(body?.role, 'software developer', 100);
  const company = cleanString(body?.company, 'a tech company', 100);
  const field = cleanString(body?.field, 'Computer Science', 100);
  const tone = cleanString(body?.tone, 'professional', 40);
  const currentText = cleanString(body?.currentText, '', 1000);
  const skills = cleanSkills(body?.skills);
  const skillsText = skills.join(', ');

  switch (type) {
    case 'summary':
      return `Generate 3 professional resume summaries for a ${role} with skills in ${skillsText || 'web development'}. Tone: ${tone}. Each summary should be 2-4 sentences (40-80 words), use strong action verbs, and highlight key competencies. Return ONLY a JSON array of 3 strings, no markdown or explanation.`;

    case 'bullet':
      return `Generate 5 strong resume bullet points for a ${role} at ${company}. Each bullet should: start with a past-tense action verb, include quantifiable metrics where possible, be specific and impactful. Return ONLY a JSON array of 5 strings, no markdown or explanation.`;

    case 'skills':
      return `Given these existing skills: [${skillsText}], suggest 8 complementary skills that would strengthen a developer resume. Focus on related technologies, tools, and frameworks. Return ONLY a JSON array of 8 skill name strings, no markdown or explanation.`;

    case 'project-description':
      return `Write 3 compelling project descriptions (2-3 sentences each) for a project using ${skillsText || 'modern web technologies'}. ${currentText ? `Current description: "${currentText}". Improve it.` : ''} Include technical details and impact metrics. Return ONLY a JSON array of 3 strings, no markdown or explanation.`;

    case 'coursework':
      return `Suggest 10 relevant coursework items for a student studying ${field}. Focus on courses most valued by tech employers. Return ONLY a JSON array of 10 course name strings, no markdown or explanation.`;

    default:
      return null;
  }
}

router.post('/suggest', async (req, res) => {
  try {
    if (isRateLimited(req.ip)) {
      return res.status(429).json({ error: 'Too many requests. Please try again in a minute.' });
    }

    const { type } = req.body ?? {};
    if (typeof type !== 'string' || !type) {
      return res.status(400).json({ error: "Missing 'type' field" });
    }

    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      return res.status(503).json({ error: 'AI service not configured' });
    }

    const prompt = buildPrompt(req.body);
    if (!prompt) {
      return res.status(400).json({ error: 'Unknown suggestion type' });
    }

    let text;
    try {
      text = await generateJsonText(prompt, { apiKey });
    } catch (err) {
      logger.error('Gemini API error:', err.statusCode || err.name);
      return res.status(503).json({ error: 'AI service temporarily unavailable' });
    }

    if (!text) {
      return res.status(503).json({ error: 'Empty AI response' });
    }

    let suggestions;
    try {
      suggestions = JSON.parse(text);
    } catch {
      logger.warn('Failed to parse Gemini response as JSON, attempting extraction');
      const match = text.match(/\[[\s\S]*\]/);
      if (!match) return res.status(503).json({ error: 'Could not parse AI response' });
      try {
        suggestions = JSON.parse(match[0]);
      } catch {
        return res.status(503).json({ error: 'Could not parse AI response' });
      }
    }

    if (!Array.isArray(suggestions)) {
      return res.status(503).json({ error: 'Could not parse AI response' });
    }
    suggestions = suggestions.filter(s => typeof s === 'string' && s.trim().length > 0);
    return res.json({ suggestions });
  } catch (err) {
    logger.error('Resume suggest error:', err.name);
    return res.status(500).json({ error: 'Internal server error' });
  }
});

module.exports = router;

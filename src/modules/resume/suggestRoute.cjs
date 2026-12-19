/* ═══════ Resume AI Suggestions Route ═══════ */
const express = require("express");
const router = express.Router();
const logger = require("../../utils/logger.cjs");

/**
 * POST /api/resume/suggest
 * Body: { type: "summary" | "bullet" | "skills" | "project-description" | "coursework", ...context }
 * Returns: { suggestions: string[] }
 *
 * Uses Google Gemini API if GEMINI_API_KEY is configured.
 * Returns 503 if not configured (client falls back to local templates).
 */

// Simple in-memory rate limiter
const rateLimitMap = new Map();
const RATE_LIMIT_WINDOW = 60000; // 1 minute
const RATE_LIMIT_MAX = 20; // max requests per window

// Behind NGINX each visitor has a distinct IP. Release inactive entries.
setInterval(() => {
  const cutoff = Date.now() - RATE_LIMIT_WINDOW;
  for (const [ip, entry] of rateLimitMap) {
    if (entry.start < cutoff) rateLimitMap.delete(ip);
  }
}, RATE_LIMIT_WINDOW).unref();

function checkRateLimit(ip) {
  const now = Date.now();
  const entry = rateLimitMap.get(ip) || { count: 0, start: now };

  if (now - entry.start > RATE_LIMIT_WINDOW) {
    entry.count = 1;
    entry.start = now;
  } else {
    entry.count++;
  }

  rateLimitMap.set(ip, entry);
  return entry.count <= RATE_LIMIT_MAX;
}

// Build the prompt based on suggestion type
function buildPrompt(body) {
  const { type, role, company, skills, field, tone, currentText } = body;

  switch (type) {
    case "summary":
      return `Generate 3 professional resume summaries for a ${role || "software developer"} with skills in ${(skills || []).join(", ") || "web development"}. Tone: ${tone || "professional"}. Each summary should be 2-4 sentences (40-80 words), use strong action verbs, and highlight key competencies. Return ONLY a JSON array of 3 strings, no markdown or explanation.`;

    case "bullet":
      return `Generate 5 strong resume bullet points for a ${role || "developer"} at ${company || "a tech company"}. Each bullet should: start with a past-tense action verb, include quantifiable metrics where possible, be specific and impactful. Return ONLY a JSON array of 5 strings, no markdown or explanation.`;

    case "skills":
      return `Given these existing skills: [${(skills || []).join(", ")}], suggest 8 complementary skills that would strengthen a developer resume. Focus on related technologies, tools, and frameworks. Return ONLY a JSON array of 8 skill name strings, no markdown or explanation.`;

    case "project-description":
      return `Write 3 compelling project descriptions (2-3 sentences each) for a project using ${(skills || []).join(", ") || "modern web technologies"}. ${currentText ? `Current description: "${currentText}". Improve it.` : ""}. Include technical details and impact metrics. Return ONLY a JSON array of 3 strings, no markdown or explanation.`;

    case "coursework":
      return `Suggest 10 relevant coursework items for a student studying ${field || "Computer Science"}. Focus on courses most valued by tech employers. Return ONLY a JSON array of 10 course name strings, no markdown or explanation.`;

    default:
      return null;
  }
}

router.post("/suggest", async (req, res) => {
  try {
    // Rate limiting
    if (!checkRateLimit(req.ip)) {
      return res.status(429).json({ error: "Too many requests. Please try again in a minute." });
    }

    const { type } = req.body;
    if (!type) {
      return res.status(400).json({ error: "Missing 'type' field" });
    }

    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      // No API key configured — client will use local fallback
      return res.status(503).json({ error: "AI service not configured" });
    }

    const prompt = buildPrompt(req.body);
    if (!prompt) {
      return res.status(400).json({ error: `Unknown suggestion type: ${type}` });
    }

    // Call Gemini API
    const response = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=${apiKey}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          contents: [{ parts: [{ text: prompt }] }],
          generationConfig: {
            temperature: 0.7,
            maxOutputTokens: 1024,
            responseMimeType: "application/json",
          },
        }),
      }
    );

    if (!response.ok) {
      const errorText = await response.text();
      logger.error(`Gemini API error: ${response.status} - ${errorText}`);
      return res.status(503).json({ error: "AI service temporarily unavailable" });
    }

    const result = await response.json();

    // Extract the text from Gemini response
    const text = result.candidates?.[0]?.content?.parts?.[0]?.text;
    if (!text) {
      return res.status(503).json({ error: "Empty AI response" });
    }

    // Parse the JSON array from the response
    let suggestions;
    try {
      suggestions = JSON.parse(text);
      if (!Array.isArray(suggestions)) {
        throw new Error("Response is not an array");
      }
      // Ensure all items are strings
      suggestions = suggestions.filter(s => typeof s === "string" && s.trim().length > 0);
    } catch (parseErr) {
      logger.warn("Failed to parse Gemini response as JSON, attempting extraction");
      // Try to extract array from text
      const match = text.match(/\[[\s\S]*\]/);
      if (match) {
        try {
          suggestions = JSON.parse(match[0]).filter(s => typeof s === "string");
        } catch {
          return res.status(503).json({ error: "Could not parse AI response" });
        }
      } else {
        return res.status(503).json({ error: "Could not parse AI response" });
      }
    }

    return res.json({ suggestions });
  } catch (err) {
    logger.error("Resume suggest error:", err.message);
    return res.status(500).json({ error: "Internal server error" });
  }
});

module.exports = router;

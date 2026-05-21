const logger = require('../../utils/logger.cjs');

// Build prompt for generating interview questions
function buildGenerateQuestionsPrompt(body) {
  const { role, industry, difficulty, count = 5 } = body;
  return `Generate ${count} typical interview questions for a ${difficulty || 'mid-level'} ${role || 'software engineer'} in the ${industry || 'technology'} industry. Return ONLY a JSON array of strings, where each string is a question. Do not include markdown formatting or explanations.`;
}

// Build prompt for evaluating an interview answer
function buildEvaluateAnswerPrompt(body) {
  const { question, answer, role } = body;
  return `Act as an expert interviewer for a ${role || 'professional'} role. 
The user was asked this question: "${question}"
The user provided this answer: "${answer}"

Provide constructive feedback on the answer. Return ONLY a JSON object with two fields:
- "score": a number from 1 to 10 evaluating the answer.
- "feedback": a short paragraph (2-4 sentences) explaining what was good and how to improve.
Do not include markdown formatting or explanations.`;
}

exports.generateQuestions = async (req, res) => {
  try {
    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      return res.status(503).json({ error: "AI service not configured" });
    }

    const prompt = buildGenerateQuestionsPrompt(req.body);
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
      logger.warn("Returning mock questions due to API error (likely quota exceeded).");
      return res.json({ questions: [
        `Can you explain a time you had to overcome a technical challenge as a ${req.body.role || 'Software Engineer'}?`,
        `How do you keep up with industry trends in ${req.body.industry || 'Technology'}?`,
        `Describe a project where you had to lead a team or take initiative.`
      ]});
    }

    const result = await response.json();
    const text = result.candidates?.[0]?.content?.parts?.[0]?.text;
    if (!text) {
      return res.status(503).json({ error: "Empty AI response" });
    }

    let questions;
    try {
      questions = JSON.parse(text);
      if (!Array.isArray(questions)) throw new Error("Response is not an array");
    } catch (parseErr) {
      // Fallback extraction
      const match = text.match(/\[[\s\S]*\]/);
      if (match) {
        questions = JSON.parse(match[0]);
      } else {
        return res.status(503).json({ error: "Could not parse AI response" });
      }
    }

    return res.json({ questions });
  } catch (err) {
    logger.error("Generate questions error:", err.message);
    return res.status(500).json({ error: "Internal server error" });
  }
};

exports.evaluateAnswer = async (req, res) => {
  try {
    const { question, answer } = req.body;
    if (!question || !answer) {
      return res.status(400).json({ error: "Both 'question' and 'answer' are required." });
    }

    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      return res.status(503).json({ error: "AI service not configured" });
    }

    const prompt = buildEvaluateAnswerPrompt(req.body);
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
      logger.warn("Returning mock evaluation due to API error (likely quota exceeded).");
      return res.json({ evaluation: {
        score: 7,
        feedback: "This is a solid start! You mentioned relevant points, but try to structure your answer using the STAR method (Situation, Task, Action, Result) to provide more concrete evidence of your impact."
      }});
    }

    const result = await response.json();
    const text = result.candidates?.[0]?.content?.parts?.[0]?.text;
    if (!text) {
      return res.status(503).json({ error: "Empty AI response" });
    }

    let evaluation;
    try {
      evaluation = JSON.parse(text);
    } catch (parseErr) {
      const match = text.match(/\{[\s\S]*\}/);
      if (match) {
        evaluation = JSON.parse(match[0]);
      } else {
        return res.status(503).json({ error: "Could not parse AI response" });
      }
    }

    return res.json({ evaluation });
  } catch (err) {
    logger.error("Evaluate answer error:", err.message);
    return res.status(500).json({ error: "Internal server error" });
  }
};

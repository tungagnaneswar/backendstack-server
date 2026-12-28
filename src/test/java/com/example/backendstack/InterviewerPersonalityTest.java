package com.example.backendstack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the extensible InterviewerPersonality system, session personality locking,
 * distinct tone across all 4 presets, and strict scoring independence across personalities.
 */
class InterviewerPersonalityTest extends BaseApiIntegrationTest {

    private static final List<String> PRESET_IDS = List.of(
            "friendly_conversational",
            "professional",
            "friendly_mentor",
            "strict_technical"
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void catalogExposesAllFourPersonalitiesWithFriendlyDefaultAndHidesPromptInstructions() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/interview/personalities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.defaultPersonalityId").value("friendly_conversational"))
                .andExpect(jsonPath("$.data.personalities", hasSize(4)))
                .andReturn();

        String raw = result.getResponse().getContentAsString();
        assertFalse(raw.contains("systemPromptInstructions"),
                "Internal systemPromptInstructions must stay strictly server-side");

        JsonNode personalities = objectMapper.readTree(raw).path("data").path("personalities");
        for (int i = 0; i < PRESET_IDS.size(); i++) {
            JsonNode item = personalities.get(i);
            assertEquals(PRESET_IDS.get(i), item.path("id").asText());
            assertFalse(item.path("name").asText("").isBlank());
            assertFalse(item.path("description").asText("").isBlank());
            assertTrue(item.path("characteristics").size() >= 3);
            assertFalse(item.path("voiceCharacteristics").path("previewSampleText").asText("").isBlank());
            assertFalse(item.path("voiceCharacteristics").path("preferredOpenAiVoice").asText("").isBlank());
        }
    }

    @Test
    void startingSessionDefaultsToFriendlyAndLocksPersonalityAcrossFollowUpTurns() throws Exception {
        // 1. Omitted personalityId resolves to default friendly_conversational
        mockMvc.perform(post("/api/interview/voice/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Explain database transaction isolation levels.",
                                  "category": "SQL & Databases"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.personality.id").value("friendly_conversational"))
                .andExpect(jsonPath("$.data.personality.isDefault").value(true))
                .andExpect(jsonPath("$.data.resolvedVoice").value("verse"))
                .andExpect(jsonPath("$.data.locked").value(true));

        // 2. Start session with friendly_mentor -> locks mentor across follow-up even if caller tries strict_technical
        MvcResult started = mockMvc.perform(post("/api/interview/voice/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Explain database transaction isolation levels.",
                                  "category": "SQL & Databases",
                                  "personalityId": "friendly_mentor",
                                  "mode": "guided"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.personality.id").value("friendly_mentor"))
                .andExpect(jsonPath("$.data.resolvedVoice").value("echo"))
                .andExpect(jsonPath("$.data.openingGreeting", containsString("home")))
                .andReturn();

        String sessionId = objectMapper.readTree(started.getResponse().getContentAsString())
                .path("data").path("sessionId").asText();

        // Attempt to pass conflicting personalityId mid-session -> session lock must win!
        mockMvc.perform(post("/api/interview/voice/follow-up")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sessionId": "%s",
                                  "personalityId": "strict_technical",
                                  "question": "Explain database transaction isolation levels.",
                                  "category": "SQL & Databases",
                                  "expectedKeyPoints": [
                                    "Dirty reads, non-repeatable reads, and phantom reads",
                                    "MVCC snapshot isolation versus locking overhead"
                                  ],
                                  "conversation": [
                                    { "role": "candidate", "text": "Isolation stops dirty reads so concurrent queries see committed data safely." }
                                  ],
                                  "durationSeconds": 14
                                }
                                """.formatted(sessionId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.personalityId").value("friendly_mentor"));
    }

    @Test
    void rejectsUnknownPersonalityIdCleanly() throws Exception {
        mockMvc.perform(post("/api/interview/voice/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Explain CAP theorem.",
                                  "category": "Distributed Systems",
                                  "personalityId": "non_existent_persona"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void allPersonalitiesProduceDistinctConversationalRepliesWhileEvaluationRemainsIdentical() throws Exception {
        Set<String> distinctReplies = new HashSet<>();
        JsonNode baselineEval = null;

        String transcript = "ConcurrentHashMap avoids a single global coarse lock unlike Collections.synchronizedMap. "
                + "First, it uses compare-and-swap CAS operations when inserting into empty bins, and synchronizes "
                + "only the head node of a bin on hash collisions. However, there is minor overhead on resizing, and "
                + "because values are volatile, iterators stay weakly consistent without ConcurrentModificationException.";

        for (String personalityId : PRESET_IDS) {
            MvcResult followUpRes = mockMvc.perform(post("/api/interview/voice/follow-up")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "personalityId": "%s",
                                      "question": "How does ConcurrentHashMap achieve thread safety?",
                                      "category": "Java Concurrency",
                                      "expectedKeyPoints": [
                                        "Compare-And-Swap (CAS) on empty bins and synchronized per-bin head node locking",
                                        "Volatile node values and weakly consistent iterators without ConcurrentModificationException",
                                        "Trade-off versus Collections.synchronizedMap coarse lock contention"
                                      ],
                                      "conversation": [
                                        { "role": "candidate", "text": "It uses lock-free CAS on empty buckets and locks only one bucket head on collision." }
                                      ],
                                      "durationSeconds": 18
                                    }
                                    """.formatted(personalityId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.personalityId").value(personalityId))
                    .andReturn();

            String replyText = objectMapper.readTree(followUpRes.getResponse().getContentAsString())
                    .path("data").path("replyText").asText();
            distinctReplies.add(replyText);

            MvcResult evalRes = mockMvc.perform(post("/api/interview/voice/evaluate")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "personalityId": "%s",
                                      "question": "How does ConcurrentHashMap achieve thread safety?",
                                      "category": "Java Concurrency",
                                      "expectedKeyPoints": [
                                        "Compare-And-Swap (CAS) on empty bins and synchronized per-bin head node locking",
                                        "Volatile node values and weakly consistent iterators without ConcurrentModificationException",
                                        "Trade-off versus Collections.synchronizedMap coarse lock contention"
                                      ],
                                      "suggestedAnswer": "ConcurrentHashMap uses CAS for empty buckets and synchronizes per-bin head nodes with volatile reads.",
                                      "transcript": "%s",
                                      "durationSeconds": 28
                                    }
                                    """.formatted(personalityId, transcript)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.personalityId").value(personalityId))
                    .andReturn();

            JsonNode data = objectMapper.readTree(evalRes.getResponse().getContentAsString()).path("data");
            if (baselineEval == null) {
                baselineEval = data;
            } else {
                assertEquals(baselineEval.path("overallScore").asInt(), data.path("overallScore").asInt(),
                        "Overall score must be identical for " + personalityId);
                assertEquals(baselineEval.path("accuracy").asInt(), data.path("accuracy").asInt(),
                        "Accuracy must be identical for " + personalityId);
                assertEquals(baselineEval.path("depth").asInt(), data.path("depth").asInt(),
                        "Depth must be identical for " + personalityId);
                assertEquals(baselineEval.path("clarity").asInt(), data.path("clarity").asInt(),
                        "Clarity must be identical for " + personalityId);
                assertEquals(baselineEval.path("confidence").asInt(), data.path("confidence").asInt(),
                        "Confidence must be identical for " + personalityId);
                assertEquals(baselineEval.path("coveredKeyPoints"), data.path("coveredKeyPoints"));
                assertEquals(baselineEval.path("missedKeyPoints"), data.path("missedKeyPoints"));
                assertEquals(baselineEval.path("detailedSummary").asText(), data.path("detailedSummary").asText());
                assertNotEquals("", data.path("detailedSummary").asText());
            }
        }

        assertEquals(4, distinctReplies.size(),
                "Each personality preset must produce distinct conversational phrasing");
    }
}

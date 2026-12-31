package com.example.backendstack;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VoiceInterviewTest extends BaseApiIntegrationTest {

    @Test
    void neverUsesClientRubricAfterSessionExpiry() throws Exception {
        mockMvc.perform(post("/api/interview/voice/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                          {"sessionId":"%s","question":"Example","transcript":"test"}
                          """.formatted(java.util.UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void fallbackDoesNotReadTheRubricAloud() throws Exception {
        mockMvc.perform(post("/api/interview/voice/follow-up")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                          {"question":"How would you handle contention?","expectedKeyPoints":["private rubric"],
                           "conversation":[{"role":"candidate","text":"Maybe"}]}
                          """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.replyText").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private rubric"))));
    }

    @Test
    void scenarioKeepsItsRubricAndAsksDifferentProbes() throws Exception {
        var id = java.util.UUID.randomUUID();
        var rubric = new com.example.backendstack.repository.CatalogRepository.VoiceRubric(
                "Original question", "Java", java.util.List.of("atomic update"), "Use merge.");
        org.mockito.Mockito.when(catalogRepository.findVoiceRubric(id)).thenReturn(java.util.Optional.of(rubric));
        org.mockito.Mockito.when(sessionDb.queryOne(org.mockito.ArgumentMatchers.contains("to_regclass('public.question_rubrics')")))
                .thenReturn(java.util.Optional.of(java.util.Map.of("ready",true)));
        org.mockito.Mockito.when(sessionDb.queryOne(org.mockito.ArgumentMatchers.contains("SELECT r.*"),
                org.mockito.ArgumentMatchers.nullable(java.util.UUID.class), org.mockito.ArgumentMatchers.nullable(java.util.UUID.class),
                org.mockito.ArgumentMatchers.nullable(java.util.UUID.class), org.mockito.ArgumentMatchers.eq(id)))
                .thenReturn(java.util.Optional.of(java.util.Map.of(
                        "topic","counters","scenario","Why was a count lost?","level","Core",
                        "foundation","Trace two writers?","challenge","How do you test it?","hint","Trace one key.")));
        var start = mockMvc.perform(post("/api/interview/voice/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"questionId":"%s","question":"Client text","adaptive":true}
                            """.formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openingQuestion").value("Why was a count lost?"))
                .andReturn();
        var session = new com.fasterxml.jackson.databind.ObjectMapper().readTree(start.getResponse().getContentAsString()).path("data").path("sessionId").asText();
        for (int n=0; n<2; n++) {
            String history = n == 0 ? "" : """
                    {"role":"candidate","text":"Unsure"},{"role":"interviewer","text":"Trace two writers?"},
                    """;
            mockMvc.perform(post("/api/interview/voice/follow-up").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                {"sessionId":"%s","question":"Client text","conversation":[%s{"role":"candidate","text":"Maybe"}]}
                                """.formatted(session,history)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.missingTopics[0]").value("atomic update"))
                    .andExpect(jsonPath("$.data.replyText").value(n==0 ? "Trace two writers?" : "How do you test it?"));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void publishedRubricTakesPrecedenceOverRequestText() throws Exception {
        var id = java.util.UUID.randomUUID();
        var rubric = new com.example.backendstack.repository.CatalogRepository.VoiceRubric(
                "Explain indexing", "SQL", java.util.List.of("index selectivity"), "Consider selectivity.");
        org.mockito.Mockito.when(catalogRepository.findVoiceRubric(id)).thenReturn(java.util.Optional.of(rubric));
        mockMvc.perform(post("/api/interview/voice/evaluate")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                            {"questionId":"%s","question":"Explain indexing","expectedKeyPoints":["cache"],
                             "transcript":"Index selectivity indicates how many distinct values are present."}
                            """.formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coveredKeyPoints[0]").value("index selectivity"));
    }

    @Test
    void shortAnswersStillEndAfterThreeTurns() throws Exception {
        mockMvc.perform(post("/api/interview/voice/follow-up")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"question":"How do you handle a crash?", "expectedKeyPoints":["transaction isolation"],
                             "conversation":[{"role":"candidate","text":"Not sure"},
                             {"role":"candidate","text":"Maybe retry"},{"role":"candidate","text":"I pass"}]}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shouldFollowUp").value(false));
    }

    @Test
    void countsLateCandidateEvidenceWithoutCreditingInterviewerHints() throws Exception {
        String hint = "{\"role\":\"interviewer\",\"text\":\"Explain cache invalidation\"},";
        String payload = """
                {"question":"How do you handle changes?", "expectedKeyPoints":["cache invalidation","transaction isolation"],
                 "conversation":[%s{"role":"candidate","text":"Transaction isolation prevents concurrent updates from interfering with each other."}]}
                """.formatted(hint.repeat(21));
        mockMvc.perform(post("/api/interview/voice/evaluate")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coveredKeyPoints.length()").value(1))
                .andExpect(jsonPath("$.data.coveredKeyPoints[0]").value("transaction isolation"))
                .andExpect(jsonPath("$.data.wpm").value(0));
    }

    @Test
    void statusReportsUnconfiguredRealtimeGracefullyInTestProfile() throws Exception {
        mockMvc.perform(get("/api/interview/voice/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.realtimeEnabled").value(false))
                .andExpect(jsonPath("$.data.mode").value("hybrid-local-coach"));
    }

    @Test
    void evaluateDistinguishesStrongTechnicalAnswerFromVagueAnswer() throws Exception {
        String strongPayload = """
                {
                  "question": "How does ConcurrentHashMap achieve thread safety?",
                  "category": "Java Concurrency",
                  "expectedKeyPoints": [
                    "Compare-And-Swap (CAS) on empty bins and synchronized per-bin head node locking",
                    "Volatile node values and weakly consistent iterators without ConcurrentModificationException",
                    "Trade-off versus Collections.synchronizedMap coarse lock contention"
                  ],
                  "suggestedAnswer": "ConcurrentHashMap uses CAS for empty buckets and synchronizes only the head node of non-empty buckets with volatile reads.",
                  "transcript": "First, ConcurrentHashMap avoids locking the entire map unlike synchronizedMap. For empty buckets it uses lock-free CAS operations, and on collisions it synchronizes only the head node of that specific bin. Because values and next pointers are volatile, readers see updates without blocking, and iterators are weakly consistent instead of throwing ConcurrentModificationException.",
                  "durationSeconds": 28
                }
                """;

        mockMvc.perform(post("/api/interview/voice/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(strongPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.overallScore").value(greaterThan(70)))
                .andExpect(jsonPath("$.data.coveredKeyPoints.length()").value(greaterThan(1)))
                .andExpect(jsonPath("$.data.engine").value("rubric-nlp"));

        String weakPayload = """
                {
                  "question": "How does ConcurrentHashMap achieve thread safety?",
                  "category": "Java Concurrency",
                  "expectedKeyPoints": [
                    "Compare-And-Swap (CAS) on empty bins and synchronized per-bin head node locking",
                    "Volatile node values and weakly consistent iterators"
                  ],
                  "transcript": "uh maybe I am not sure",
                  "durationSeconds": 10
                }
                """;

        mockMvc.perform(post("/api/interview/voice/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weakPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.overallScore").value(lessThan(45)))
                .andExpect(jsonPath("$.data.missedKeyPoints.length()").value(2));
    }

    @Test
    void followUpProbesUncoveredRubricConcept() throws Exception {
        String payload = """
                {
                  "question": "Explain database transaction isolation levels.",
                  "category": "SQL & Databases",
                  "expectedKeyPoints": [
                    "Dirty reads, non-repeatable reads, and phantom reads",
                    "MVCC snapshot isolation versus locking overhead"
                  ],
                  "conversation": [
                    { "role": "candidate", "text": "Isolation prevents dirty reads and keeps transactions separated from each other when running concurrently." }
                  ],
                  "durationSeconds": 12
                }
                """;

        mockMvc.perform(post("/api/interview/voice/follow-up")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.shouldFollowUp").value(true))
                .andExpect(jsonPath("$.data.missingTopics.length()").value(greaterThan(0)));
    }
}

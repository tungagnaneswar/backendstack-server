package com.example.backendstack;

import com.example.backendstack.service.InterviewEvaluationEngine;
import com.example.backendstack.service.InterviewLlmOrchestrator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdaptiveScoringTest {
    @Test
    void weightsVerifiedEvidenceAndRejectsInventedQuotes() throws Exception {
        var model = mock(InterviewLlmOrchestrator.class);
        when(model.isAnyAiConfigured()).thenReturn(true);
        var node = new ObjectMapper().readTree("""
            {"accuracy":90,"depth":80,"application":70,"reasoning":60,"clarity":40,
             "coveredKeyPoints":["counter"],"missedKeyPoints":[],
             "evidence":{"accuracy":"merge","depth":"atomic","reasoning":"lost updates",
                         "application":"counter","clarity":"atomic merge"}}
            """);
        when(model.generateJson(anyString(),anyString())).thenReturn(Optional.of(
                new InterviewLlmOrchestrator.JsonResult("openai",node)));
        var grader = new InterviewEvaluationEngine(model);
        var cmd = new InterviewEvaluationEngine.EvaluationCommand("How?","Java",List.of("counter"),"",
                "An atomic merge prevents lost updates to a counter.",List.of(),0,"");
        var result = grader.evaluateVoice(cmd);
        assertEquals(78,result.overallScore());
        assertEquals(5,result.evidence().size());
        ((com.fasterxml.jackson.databind.node.ObjectNode)node.get("evidence")).put("depth","fabricated");
        assertEquals("rubric-nlp",grader.evaluateVoice(cmd).engine());
    }
}

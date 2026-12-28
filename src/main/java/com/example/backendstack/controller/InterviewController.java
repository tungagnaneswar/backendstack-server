package com.example.backendstack.controller;

import com.example.backendstack.dto.AiDtos.AiErrorResponse;
import com.example.backendstack.dto.AiDtos.EvaluateAnswerRequest;
import com.example.backendstack.dto.AiDtos.GenerateQuestionsRequest;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.InterviewerPersonalityDtos.InterviewerPersonalityPublicDto;
import com.example.backendstack.dto.InterviewerPersonalityDtos.PersonalityCatalogResponse;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.service.InterviewService;
import com.example.backendstack.service.InterviewerPersonalityRegistry;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interview personality discovery, question generation, and answer evaluation ({@code /api/interview/*}).
 */
@RestController
@RequestMapping("/api/interview")
@RequiredArgsConstructor
public class InterviewController {

    private final InterviewService interviewService;
    private final InterviewerPersonalityRegistry personalityRegistry;

    @GetMapping("/personalities")
    public ApiResponse.SuccessPayload<PersonalityCatalogResponse> listPersonalities() {
        return ApiResponse.ok(personalityRegistry.getPublicCatalog());
    }

    @GetMapping("/personalities/{id}")
    public ApiResponse.SuccessPayload<InterviewerPersonalityPublicDto> getPersonality(@PathVariable String id) {
        return ApiResponse.ok(personalityRegistry.toPublicDto(personalityRegistry.requireById(id)));
    }

    @PostMapping("/generate-questions")
    public ResponseEntity<?> generateQuestions(
            @RequestBody(required = false) GenerateQuestionsRequest request,
            HttpServletRequest httpRequest
    ) {
        try {
            return ResponseEntity.ok(interviewService.generateQuestions(
                    request != null ? request : new GenerateQuestionsRequest(null, null, null, null, null),
                    httpRequest.getRemoteAddr()
            ));
        } catch (ApiException ex) {
            return ResponseEntity.status(ex.getStatus()).body(new AiErrorResponse(ex.getMessage()));
        }
    }

    @PostMapping("/evaluate-answer")
    public ResponseEntity<?> evaluateAnswer(
            @RequestBody(required = false) EvaluateAnswerRequest request,
            HttpServletRequest httpRequest
    ) {
        try {
            return ResponseEntity.ok(interviewService.evaluateAnswer(
                    request != null ? request : new EvaluateAnswerRequest(null, null, null),
                    httpRequest.getRemoteAddr()
            ));
        } catch (ApiException ex) {
            return ResponseEntity.status(ex.getStatus()).body(new AiErrorResponse(ex.getMessage()));
        }
    }
}

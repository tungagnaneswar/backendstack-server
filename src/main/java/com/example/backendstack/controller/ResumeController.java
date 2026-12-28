package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.AiDtos.AiErrorResponse;
import com.example.backendstack.dto.AiDtos.ResumeSuggestRequest;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.service.ResumeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI-powered resume suggestions endpoint ({@code POST /api/resume/suggest}).
 */
@RestController
@RequestMapping("/api/resume")
@RequiredArgsConstructor
public class ResumeController {

    private final ResumeService resumeService;

    @PostMapping("/suggest")
    public ResponseEntity<?> suggest(
            @RequestBody(required = false) ResumeSuggestRequest request,
            HttpServletRequest httpRequest
    ) {
        try {
            return ResponseEntity.ok(resumeService.suggest(
                    request != null ? request : new ResumeSuggestRequest(null, null, null, null, null, null, null),
                    httpRequest.getRemoteAddr()
            ));
        } catch (ApiException ex) {
            return ResponseEntity.status(ex.getStatus()).body(new AiErrorResponse(ex.getMessage()));
        }
    }
}

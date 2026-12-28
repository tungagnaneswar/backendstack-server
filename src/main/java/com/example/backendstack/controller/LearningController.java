package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.LearningDtos.ContactRequest;
import com.example.backendstack.dto.LearningDtos.DraftResponse;
import com.example.backendstack.dto.LearningDtos.DraftVersionResponse;
import com.example.backendstack.dto.LearningDtos.ImportGuestRequest;
import com.example.backendstack.dto.LearningDtos.ImportGuestResponse;
import com.example.backendstack.dto.LearningDtos.InterviewAnswerRequest;
import com.example.backendstack.dto.LearningDtos.LearningStateResponse;
import com.example.backendstack.dto.LearningDtos.LessonRefRequest;
import com.example.backendstack.dto.LearningDtos.PasswordChangeRequest;
import com.example.backendstack.dto.LearningDtos.PracticeAttemptRequest;
import com.example.backendstack.dto.LearningDtos.QuizSubmitRequest;
import com.example.backendstack.dto.LearningDtos.QuizSubmitResponse;
import com.example.backendstack.dto.LearningDtos.SaveDraftRequest;
import com.example.backendstack.dto.LearningDtos.SaveListRequest;
import com.example.backendstack.dto.LearningDtos.ThemeUpdateRequest;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.LearningService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Learner workspace, progress, practice drafts/attempts, quizzes, and contact endpoints
 * under {@code /api/learning}.
 */
@RestController
@RequestMapping("/api/learning")
@RequiredArgsConstructor
public class LearningController {

    private final LearningService learning;

    @PostMapping("/contact")
    public ApiResponse.SuccessPayload<Map<String, Object>> submitContact(
            @RequestBody(required = false) ContactRequest request
    ) {
        return ApiResponse.ok(learning.submitContact(
                request != null ? request : new ContactRequest(null, null, null, null, null)));
    }

    @GetMapping
    public ApiResponse.SuccessPayload<LearningStateResponse> getState(@AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(learning.getState(user.id()));
    }

    @PostMapping("/import")
    public ApiResponse.SuccessPayload<ImportGuestResponse> importGuest(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) ImportGuestRequest request
    ) {
        return ApiResponse.ok(learning.importGuest(user.id(),
                request != null ? request : new ImportGuestRequest(null, null, null)));
    }

    @PutMapping("/password")
    public ApiResponse.SuccessPayload<Map<String, Object>> changePassword(
            @RequestBody(required = false) PasswordChangeRequest request
    ) {
        return ApiResponse.ok(learning.changePassword(
                request != null ? request : new PasswordChangeRequest(null, null)));
    }

    @PutMapping("/lessons")
    public ApiResponse.SuccessPayload<Map<String, Object>> completeLesson(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) LessonRefRequest request
    ) {
        return ApiResponse.ok(learning.completeLesson(user.id(),
                request != null ? request : new LessonRefRequest(null, null)));
    }

    @PutMapping("/lists/{list}/{id}")
    public ApiResponse.SuccessPayload<Map<String, Object>> saveListItem(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String list,
            @PathVariable String id,
            @RequestBody(required = false) SaveListRequest request
    ) {
        return ApiResponse.ok(learning.saveListItem(user.id(), list, id,
                request != null ? request : new SaveListRequest(null)));
    }

    @PutMapping("/theme")
    public ApiResponse.SuccessPayload<Map<String, Object>> updateTheme(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) ThemeUpdateRequest request
    ) {
        return ApiResponse.ok(learning.updateTheme(user.id(),
                request != null ? request : new ThemeUpdateRequest(null)));
    }

    @GetMapping("/drafts/{id}")
    public ApiResponse.SuccessPayload<DraftResponse> getDraft(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String id
    ) {
        return ApiResponse.ok(learning.getDraft(user.id(), id));
    }

    @PutMapping("/drafts/{id}")
    public ApiResponse.SuccessPayload<DraftVersionResponse> saveDraft(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String id,
            @RequestBody(required = false) SaveDraftRequest request
    ) {
        return ApiResponse.ok(learning.saveDraft(user.id(), id,
                request != null ? request : new SaveDraftRequest(null, null)));
    }

    @PostMapping("/attempts/{id}")
    public ApiResponse.SuccessPayload<Map<String, Object>> recordAttempt(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String id,
            @RequestBody(required = false) PracticeAttemptRequest request
    ) {
        return ApiResponse.ok(learning.recordAttempt(user.id(), id,
                request != null ? request : new PracticeAttemptRequest(null, null, null, null, null, null)));
    }

    @GetMapping("/quizzes")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> listQuizzes(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ApiResponse.ok(learning.listQuizzes(user.id()));
    }

    @GetMapping("/quizzes/{id}")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> getQuizQuestions(@PathVariable String id) {
        return ApiResponse.ok(learning.getQuizQuestions(id));
    }

    @PostMapping("/quizzes/{id}")
    public ApiResponse.SuccessPayload<QuizSubmitResponse> submitQuiz(
            @PathVariable String id,
            @RequestBody(required = false) QuizSubmitRequest request
    ) {
        return ApiResponse.ok(learning.submitQuiz(id, request != null ? request : new QuizSubmitRequest(null)));
    }

    @PostMapping("/lessons/visit")
    public ApiResponse.SuccessPayload<Map<String, Object>> visitLesson(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) LessonRefRequest request
    ) {
        return ApiResponse.ok(learning.visitLesson(user.id(),
                request != null ? request : new LessonRefRequest(null, null)));
    }

    @PostMapping("/interviews")
    public ApiResponse.SuccessPayload<Map<String, Object>> saveInterview(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) InterviewAnswerRequest request
    ) {
        return ApiResponse.ok(learning.saveInterviewAnswer(user.id(),
                request != null ? request : new InterviewAnswerRequest(null, null, null, null, null, null)));
    }

    @GetMapping("/interviews")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> listInterviews(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ApiResponse.ok(learning.listInterviewAnswers(user.id()));
    }
}

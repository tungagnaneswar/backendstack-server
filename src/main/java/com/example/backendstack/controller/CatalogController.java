package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.service.CatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Public read-only catalog endpoints consumed by Next.js server components.
 */
@RestController
@RequestMapping("/api/catalog")
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalogService;

    @GetMapping("/courses")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> courses() {
        return ApiResponse.ok(catalogService.getCourses());
    }

    @GetMapping("/courses/{course}/{lesson}")
    public ApiResponse.SuccessPayload<Map<String, Object>> lesson(
            @PathVariable String course,
            @PathVariable String lesson
    ) {
        return ApiResponse.ok(catalogService.getLesson(course, lesson));
    }

    @GetMapping("/tracks")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> tracks() {
        return ApiResponse.ok(catalogService.getTracks());
    }

    @GetMapping("/practice")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> practice(@RequestParam(required = false) String track) {
        return ApiResponse.ok(catalogService.getPracticeProblems(track));
    }

    @GetMapping("/practice/{track}/{id}")
    public ApiResponse.SuccessPayload<Map<String, Object>> problem(
            @PathVariable String track,
            @PathVariable String id
    ) {
        return ApiResponse.ok(catalogService.getProblem(track, id));
    }

    @GetMapping("/articles")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> articles() {
        return ApiResponse.ok(catalogService.getArticles());
    }

    @GetMapping("/articles/{slug}")
    public ApiResponse.SuccessPayload<Map<String, Object>> article(@PathVariable String slug) {
        return ApiResponse.ok(catalogService.getArticle(slug));
    }

    @GetMapping("/resources")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> resources() {
        return ApiResponse.ok(catalogService.getResources());
    }

    @GetMapping("/interview-questions")
    public ApiResponse.SuccessPayload<Map<String, Object>> interviewQuestions() {
        return ApiResponse.ok(catalogService.getInterviewQuestions());
    }

    @GetMapping("/voice-questions")
    public ApiResponse.SuccessPayload<List<Map<String, Object>>> voiceQuestions() {
        return ApiResponse.ok(catalogService.getVoiceQuestions());
    }
}

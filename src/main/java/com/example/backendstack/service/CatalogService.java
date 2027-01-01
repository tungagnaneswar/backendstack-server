package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.repository.CatalogRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Service layer for public read-only catalog queries.
 */
@Service
@RequiredArgsConstructor
public class CatalogService {

    private final CatalogRepository catalogRepository;

    public List<Map<String, Object>> getCourses() {
        return catalogRepository.findCourses();
    }

    public Map<String, Object> getLesson(String courseSlug, String lessonSlug) {
        return catalogRepository.findLesson(courseSlug, lessonSlug)
                .orElseThrow(() -> ApiException.notFound("Content not found."));
    }

    public List<Map<String, Object>> getTracks() {
        return catalogRepository.findTracks();
    }

    public List<Map<String, Object>> getPracticeProblems(String track) {
        return catalogRepository.findPracticeProblems(track);
    }

    public Map<String, Object> getProblem(String trackSlug, String problemId) {
        return catalogRepository.findProblem(trackSlug, problemId)
                .orElseThrow(() -> ApiException.notFound("Content not found."));
    }

    public List<Map<String, Object>> getArticles() {
        return catalogRepository.findArticles();
    }

    public Map<String, Object> getArticle(String slug) {
        return catalogRepository.findArticle(slug)
                .orElseThrow(() -> ApiException.notFound("Content not found."));
    }

    public List<Map<String, Object>> getResources() {
        return catalogRepository.findResources();
    }

    public Map<String, Object> getInterviewQuestions() {
        return catalogRepository.findInterviewQuestions();
    }

    public List<Map<String, Object>> getVoiceQuestions() {
        return catalogRepository.findVoiceQuestions();
    }
}

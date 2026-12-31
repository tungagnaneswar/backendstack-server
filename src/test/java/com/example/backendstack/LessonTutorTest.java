package com.example.backendstack;

import com.example.backendstack.exception.ApiException;
import com.example.backendstack.service.CatalogService;
import com.example.backendstack.service.LessonTutorService;
import com.example.backendstack.service.LessonTutorService.Question;
import com.example.backendstack.service.OpenAiClientService;
import com.example.backendstack.util.RateLimiterUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LessonTutorTest {
    final CatalogService catalog = mock(CatalogService.class);
    final OpenAiClientService ai = mock(OpenAiClientService.class);
    final LessonTutorService service = new LessonTutorService(catalog, ai, new ObjectMapper(), new RateLimiterUtil());
    final UUID account = UUID.randomUUID();
    final Question ask = new Question("java", "sets", "order", "Why retain order?");

    void configure() {
        when(ai.isConfigured()).thenReturn(true);
        when(catalog.getLesson("java", "sets")).thenReturn(Map.of("sections", List.of(
                Map.of("id", "order", "title", "Sets", "content", "LinkedHashSet retains order."),
                Map.of("id", "other", "content", "not selected"))));
    }

    @Test void usesPublishedSectionAndLimitsRequests() {
        configure();
        when(ai.generateStructuredJson(anyString(), anyString(), eq(500))).thenReturn(
                "{\"explanation\":\"Keeps the first seen order.\",\"check\":\"Which set?\"}");
        for (int i = 0; i < 6; i++) assertEquals("order", service.ask(account, ask).section());
        assertEquals(429, assertThrows(ApiException.class, () -> service.ask(account, ask)).getStatus().value());
        verify(ai, times(6)).generateStructuredJson(anyString(), argThat(text ->
                text.contains("LinkedHashSet") && !text.contains("not selected") && !text.contains(account.toString())), eq(500));
    }

    @Test void rejectsMissingContentAndInvalidModelOutput() {
        assertEquals(503, assertThrows(ApiException.class, () -> service.ask(account, ask)).getStatus().value());
        configure();
        assertEquals(404, assertThrows(ApiException.class, () -> service.ask(account,
                new Question("java", "sets", "absent", "Help"))).getStatus().value());
        assertEquals(400, assertThrows(ApiException.class, () -> service.ask(account,
                new Question("java", "sets", "order", "a".repeat(801)))).getStatus().value());
        verify(ai, never()).generateStructuredJson(anyString(), anyString(), anyInt());
        when(ai.generateStructuredJson(anyString(), anyString(), eq(500))).thenReturn("{}");
        assertEquals(503, assertThrows(ApiException.class, () -> service.ask(account, ask)).getStatus().value());
    }
}

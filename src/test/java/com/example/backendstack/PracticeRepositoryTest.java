package com.example.backendstack;

import com.example.backendstack.mapper.CatalogMapper;
import com.example.backendstack.repository.CatalogRepository;
import com.example.backendstack.repository.LearningRepository;
import com.example.backendstack.repository.SessionDb;
import com.example.backendstack.security.SessionContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PracticeRepositoryTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final SessionDb db = new SessionDb(jdbc, transactions, new ObjectMapper());
    private final CatalogRepository catalog = new CatalogRepository(db, new CatalogMapper(db));
    private final LearningRepository learning = new LearningRepository(db);

    @Test
    void trackFilterIsOptionalAndParameterized() {
        catalog.findPracticeProblems(null);
        catalog.findPracticeProblems("sql");
        verify(jdbc).queryForList(contains("ORDER BY t.position, p.position"), any(Object[].class));
        verify(jdbc).queryForList(contains("AND p.track_slug = ? ORDER BY p.position"), eq("sql"));
    }

    @Test
    void detailAndOrderedTrackNavigationUseOneRead() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", "sql");
        row.put("cases", "[]");
        row.put("siblings", "[{\"id\":\"a\",\"title\":\"First\"},{\"id\":\"b\",\"title\":\"Second\"}]");
        when(jdbc.queryForList(contains("AS siblings"), eq("sql"), eq("sql"), eq("b"))).thenReturn(List.of(row));
        var result = catalog.findProblem("sql", "b").orElseThrow();
        assertEquals(List.of(Map.of("id", "a", "title", "First"), Map.of("id", "b", "title", "Second")), result.get("siblings"));
        assertFalse(row.containsKey("siblings"));
        verify(jdbc, only()).queryForList(anyString(), any(Object[].class));
    }

    @Test
    void writesRequireSessionAndBindScopeOncePerStatement() {
        var user = UUID.randomUUID();
        var request = UUID.randomUUID();
        when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        assertThrows(IllegalStateException.class, () -> learning.saveDraft(user, "a", "code", 0));
        verifyNoInteractions(jdbc);
        when(jdbc.queryForList(contains("UPDATE practice_drafts"), eq("code"), eq(user), eq("a"), eq(3), eq("a")))
                .thenReturn(List.of(Map.of("version", 4)));
        SessionContext.runWithSession("learner", () -> {
            assertEquals(4, learning.saveDraft(user, "a", "code", 3).orElseThrow());
            assertTrue(learning.saveDraft(user, "a", "stale", 2).isEmpty());
            assertFalse(learning.recordAttempt(user, "a", 1, request, "run", "passed", 10, List.of("passed"), false));
            return null;
        });
        verify(jdbc, times(3)).queryForObject(contains("set_config"), any(RowMapper.class), eq("learner"), eq(""));
        verify(jdbc, times(3)).queryForList(anyString(), any(Object[].class));
        verify(jdbc).queryForList(contains("INSERT INTO practice_attempts"), eq("a"), eq(1), eq(false), eq(1), eq(1),
                eq("a"), eq(1), eq("run"), eq(user), eq(1), eq(request), eq("run"), eq("passed"), eq(10), any(SqlArrayValue.class));
    }
}

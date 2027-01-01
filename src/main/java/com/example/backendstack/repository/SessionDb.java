package com.example.backendstack.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.security.SessionContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Array;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Executes PostgreSQL queries and transactions using the runtime connection pool
 * ({@code backendstack_app}) while binding transaction-local {@code bs.session}
 * and {@code bs.webhook} settings whenever a {@link SessionContext} is active.
 */
@Component
public class SessionDb {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate txTemplate;
    private final ObjectMapper objectMapper;

    public SessionDb(
            @Qualifier("runtimeJdbcTemplate") JdbcTemplate jdbc,
            PlatformTransactionManager txManager,
            ObjectMapper objectMapper
    ) {
        this.jdbc = jdbc;
        this.txTemplate = new TransactionTemplate(txManager);
        this.objectMapper = objectMapper;
    }

    public <T> T inTransaction(Supplier<T> work) {
        SessionContext.Scope scope = SessionContext.current();
        if (scope == null) {
            throw new IllegalStateException("Missing database session context");
        }
        return txTemplate.execute(status -> {
            bindScope(scope);
            return work.get();
        });
    }

    public <T> T scoped(Supplier<T> work) {
        SessionContext.Scope scope = SessionContext.current();
        if (scope == null) {
            return work.get();
        }
        return txTemplate.execute(status -> {
            bindScope(scope);
            return work.get();
        });
    }

    public <T> T inVerifiedWebhook(Supplier<T> work) {
        return SessionContext.runWithVerifiedWebhook(() -> inTransaction(work));
    }

    public List<Map<String, Object>> queryList(String sql, Object... args) {
        return scoped(() -> jdbc.queryForList(sql, args));
    }

    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
        return scoped(() -> jdbc.query(sql, mapper, args));
    }

    public Optional<Map<String, Object>> queryOne(String sql, Object... args) {
        List<Map<String, Object>> rows = queryList(sql, args);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    // Single-statement writes still require a session. queryOne already binds it
    // transactionally, so wrapping that call in inTransaction would bind twice.
    public Optional<Map<String, Object>> queryOneInSession(String sql, Object... args) {
        if (SessionContext.current() == null) {
            throw new IllegalStateException("Missing database session context");
        }
        return queryOne(sql, args);
    }

    public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... args) {
        List<T> rows = query(sql, mapper, args);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public int update(String sql, Object... args) {
        return scoped(() -> jdbc.update(sql, args));
    }

    public Object parseJson(Object value) {
        if (value == null) {
            return null;
        }
        String raw = value instanceof String s ? s : value.toString();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, Object.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse JSONB column", ex);
        }
    }

    public String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSONB parameter", ex);
        }
    }

    public List<String> toStringList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof Array sqlArray) {
            try {
                Object arr = sqlArray.getArray();
                if (arr instanceof String[] strings) {
                    return List.of(strings);
                }
                if (arr instanceof Object[] objects) {
                    return java.util.Arrays.stream(objects)
                            .filter(java.util.Objects::nonNull)
                            .map(Object::toString)
                            .toList();
                }
            } catch (SQLException ex) {
                throw new IllegalStateException("Failed to read PostgreSQL array", ex);
            }
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    public Array createArray(String pgType, Object[] values) {
        return scoped(() -> jdbc.execute((java.sql.Connection conn) -> conn.createArrayOf(pgType, values)));
    }

    private void bindScope(SessionContext.Scope scope) {
        jdbc.queryForObject(
                "SELECT set_config('bs.session', ?, true), set_config('bs.webhook', ?, true)",
                (rs, rowNum) -> null,
                scope.sid() == null ? "" : scope.sid(),
                scope.webhook() == null ? "" : scope.webhook()
        );
    }
}

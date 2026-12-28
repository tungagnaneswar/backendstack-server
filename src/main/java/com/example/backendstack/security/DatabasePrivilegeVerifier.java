package com.example.backendstack.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Verifies at startup that neither database login owns tables, bypasses RLS,
 * or holds dangerous cluster/schema privileges. Mirrors {@code verifyRuntime}
 * and {@code verifyAuth} from {@code postgres.cjs}.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.security.verify-db-privileges", havingValue = "true", matchIfMissing = true)
public class DatabasePrivilegeVerifier {
    private static final String VERIFY_RUNTIME_SQL = """
            SELECT NOT (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole)
              AND pg_has_role(current_user,'backendstack_app','USAGE')
              AND NOT has_schema_privilege(current_user,'public','CREATE')
              AND NOT has_column_privilege(current_user,'public.users','role','UPDATE')
              AND NOT has_function_privilege(current_user,'bs.issue(uuid,int,uuid,text,text)','EXECUTE')
              AND NOT has_table_privilege(current_user,'public.user_tokens','SELECT')
              AND NOT EXISTS (SELECT FROM pg_class WHERE relnamespace='public'::regnamespace
                AND relkind IN ('r','p') AND pg_has_role(current_user,relowner,'USAGE'))
              AND row_security_active('public.users') AND row_security_active('public.payments')
              AND row_security_active('public.user_profile') AND bs.actor() IS NULL AS safe
            FROM pg_roles WHERE rolname=current_user
            """;

    private static final String VERIFY_AUTH_SQL = """
            SELECT NOT (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole)
              AND pg_has_role(current_user,'backendstack_auth','USAGE')
              AND NOT has_schema_privilege(current_user,'public','CREATE')
              AND NOT has_any_column_privilege(current_user,'public.users','SELECT')
              AND NOT has_function_privilege(current_user,'bs.actor()','EXECUTE')
              AND has_function_privilege(current_user,'bs.issue(uuid,int,uuid,text,text)','EXECUTE') AS safe
            FROM pg_roles WHERE rolname=current_user
            """;

    @Qualifier("runtimeJdbcTemplate")
    private final JdbcTemplate runtimeJdbc;

    @Qualifier("authJdbcTemplate")
    private final JdbcTemplate authJdbc;

    @EventListener(ApplicationReadyEvent.class)
    public void verifyOnStartup() {
        Boolean runtimeSafe = runtimeJdbc.queryForObject(VERIFY_RUNTIME_SQL, Boolean.class);
        if (!Boolean.TRUE.equals(runtimeSafe)) {
            throw new IllegalStateException("UNSAFE_RUNTIME: Runtime database login failed least-privilege RLS check.");
        }
        Boolean authSafe = authJdbc.queryForObject(VERIFY_AUTH_SQL, Boolean.class);
        if (!Boolean.TRUE.equals(authSafe)) {
            throw new IllegalStateException("UNSAFE_AUTH: Authentication database login failed least-privilege check.");
        }
        log.info("PostgreSQL least-privilege & RLS checks passed for both runtime and auth pools.");
    }
}

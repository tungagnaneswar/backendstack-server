package com.example.backendstack;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * Lightweight no-op {@link PlatformTransactionManager} for {@code app.db.enabled=false}
 * unit/MockMvc integration tests where JPA repositories are mocked.
 */
@TestConfiguration
public class NoOpTransactionManagerConfig {

    @Bean({"transactionManager", "authTransactionManager"})
    @Primary
    public PlatformTransactionManager transactionManager() {
        return new AbstractPlatformTransactionManager() {
            private static final long serialVersionUID = 1L;

            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
                // No-op in mocked test mode.
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
                // No-op in mocked test mode.
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
                // No-op in mocked test mode.
            }
        };
    }
}

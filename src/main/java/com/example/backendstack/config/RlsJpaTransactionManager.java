package com.example.backendstack.config;

import com.example.backendstack.security.SessionContext;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.PreparedStatement;

/**
 * Custom {@link JpaTransactionManager} that binds PostgreSQL transaction-local
 * {@code bs.session} and {@code bs.webhook} settings at the start of every
 * transaction whenever a {@link SessionContext} scope is active.
 */
public class RlsJpaTransactionManager extends JpaTransactionManager {

    private static final long serialVersionUID = 1L;

    public RlsJpaTransactionManager(EntityManagerFactory emf) {
        super(emf);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        SessionContext.Scope scope = SessionContext.current();
        if (scope == null) {
            return;
        }
        EntityManagerHolder holder =
                (EntityManagerHolder) TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
        if (holder == null) {
            return;
        }
        Session hibernateSession = holder.getEntityManager().unwrap(Session.class);
        hibernateSession.doWork(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT set_config('bs.session', ?, true), set_config('bs.webhook', ?, true)")) {
                ps.setString(1, scope.sid() == null ? "" : scope.sid());
                ps.setString(2, scope.webhook() == null ? "" : scope.webhook());
                ps.execute();
            }
        });
    }
}

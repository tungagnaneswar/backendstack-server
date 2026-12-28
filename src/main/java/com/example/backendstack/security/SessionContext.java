package com.example.backendstack.security;

import java.util.function.Supplier;

/**
 * Thread-local holder for the active PostgreSQL RLS session scope
 * ({@code bs.session} or {@code bs.webhook = 'verified'}).
 */
public final class SessionContext {

    public record Scope(String sid, String webhook) {
    }

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private SessionContext() {
    }

    public static Scope current() {
        return CURRENT.get();
    }

    public static <T> T runWithSession(String sid, Supplier<T> action) {
        Scope previous = CURRENT.get();
        CURRENT.set(new Scope(sid, null));
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    public static <T> T runWithVerifiedWebhook(Supplier<T> action) {
        Scope previous = CURRENT.get();
        CURRENT.set(new Scope(null, "verified"));
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    private static void restore(Scope previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}

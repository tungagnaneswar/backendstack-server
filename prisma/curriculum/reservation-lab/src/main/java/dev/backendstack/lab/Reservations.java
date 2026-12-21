package dev.backendstack.lab;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class Reservations {
    private final JdbcTemplate db;

    public Reservations(JdbcTemplate db) {
        this.db = db;
    }

    public record Receipt(long id, long book, boolean replay) {}

    // The exercise assumes PostgreSQL READ COMMITTED and a stable book catalogue.
    @Transactional
    public Receipt reserve(String reader, long book, UUID key) {
        if (!Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS (SELECT FROM books WHERE id=?)", Boolean.class, book))) {
            throw new ResponseStatusException(NOT_FOUND);
        }
        var ids = db.queryForList("""
            INSERT INTO reservations(reader,request_key,book_id)
            VALUES (?,?,?) ON CONFLICT (reader,request_key) DO NOTHING RETURNING id
            """, Long.class, reader, key, book);
        if (ids.isEmpty()) {
            var old = db.queryForObject("""
                SELECT id,book_id FROM reservations WHERE reader=? AND request_key=?
                """, (rs, row) -> new Receipt(rs.getLong(1), rs.getLong(2), true), reader, key);
            if (old == null || old.book() != book) throw new ResponseStatusException(CONFLICT);
            return old;
        }

        int changed = db.update("""
            UPDATE books SET available=available-1 WHERE id=? AND available>0
            """, book);
        if (changed != 1) throw new ResponseStatusException(CONFLICT);
        long id = ids.getFirst();
        db.update("INSERT INTO outbox(reservation_id) VALUES (?)", id);
        return new Receipt(id, book, false);
    }
}

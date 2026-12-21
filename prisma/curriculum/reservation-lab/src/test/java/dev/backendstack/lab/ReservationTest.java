package dev.backendstack.lab;

import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ReservationTest {
    @Autowired MockMvc api;
    @Autowired JdbcTemplate db;

    @BeforeEach
    void resetFixtures() {
        assertEquals("reservation_lab_test", db.queryForObject("select current_database()", String.class));
        db.update("DELETE FROM outbox");
        db.update("DELETE FROM reservations");
        db.update("UPDATE books SET available=CASE id WHEN 10 THEN 1 WHEN 20 THEN 2 ELSE 0 END");
    }

    int reserve(String reader, int book, UUID key) throws Exception {
        return api.perform(post("/books/{id}/reservations", book).with(user(reader)).with(csrf())
            .header("Idempotency-Key", key)).andReturn().getResponse().getStatus();
    }

    void checkState(int book, int stock, int count) {
        assertEquals(stock, db.queryForObject("SELECT available FROM books WHERE id=?", Integer.class, book));
        assertEquals(count, db.queryForObject("SELECT count(*) FROM reservations", Integer.class));
        assertEquals(count, db.queryForObject("SELECT count(*) FROM outbox", Integer.class));
    }

    @Test
    void validateIdentityAndForgeryToken() throws Exception {
        api.perform(get("/books/10").with(httpBasic("isha", "incorrect"))).andExpect(status().isUnauthorized());
        api.perform(post("/books/10/reservations").with(user("isha"))).andExpect(status().isForbidden());
        api.perform(post("/books/10/reservations").with(user("isha")).with(csrf())).andExpect(status().isBadRequest());
        checkState(10, 1, 0);
    }

    @Test @WithMockUser
    void readsThroughHibernate() throws Exception {
        api.perform(get("/books/10")).andExpect(status().isOk()).andExpect(content().string("1"));
        api.perform(get("/books/999")).andExpect(status().isNotFound());
    }

    @Test
    void failureRollsBackAndRetryDoesNotChargeTwice() throws Exception {
        UUID key = UUID.randomUUID();
        assertEquals(409, reserve("isha", 30, key));
        checkState(30, 0, 0);
        assertEquals(201, reserve("isha", 20, key));
        assertEquals(200, reserve("isha", 20, key));
        assertEquals(409, reserve("isha", 10, key));
        checkState(20, 1, 1);
        assertEquals(201, reserve("ben", 20, key));
        checkState(20, 0, 2);
    }

    @Test
    void parallelRequestsForTheLastCopy() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CyclicBarrier(2);
            Callable<Integer> request = () -> {
                gate.await(5, SECONDS);
                return reserve("isha", 10, UUID.randomUUID());
            };
            var a = pool.submit(request);
            var b = pool.submit(request);
            assertEquals(java.util.Set.of(201,409), java.util.Set.of(a.get(10,SECONDS), b.get(10,SECONDS)));
        }
        checkState(10, 0, 1);
    }
}

package dev.backendstack.lab;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RetryHttpTest {
    @LocalServerPort int port;
    @Value("${spring.security.user.password}") String password;
    @Autowired JdbcTemplate db;

    private HttpRequest.Builder request(String path) {
        String basic = Base64.getEncoder().encodeToString(("isha:" + password).getBytes(UTF_8));
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .header("Authorization", "Basic " + basic);
    }

    @Test
    void retryWithSessionCookieAndRealToken() throws Exception {
        assertEquals("reservation_lab_test", db.queryForObject("select current_database()", String.class));
        // Use a separate book so the MockMvc tests can run in either order.
        long book = 901;
        db.update("INSERT INTO books(id,available) VALUES (?,2)", book);
        try (var client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build()) {
            var text = HttpResponse.BodyHandlers.ofString();
            var csrf = client.send(request("/csrf").GET().build(), text);
            assertEquals(200, csrf.statusCode());
            var reserve = request("/books/" + book + "/reservations")
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .header("X-CSRF-TOKEN", csrf.body())
                    .POST(HttpRequest.BodyPublishers.noBody()).build();

            var first = client.send(reserve, text);
            var retry = client.send(reserve, text);
            assertEquals(201, first.statusCode());
            assertEquals(200, retry.statusCode());
            var json = new com.fasterxml.jackson.databind.ObjectMapper();
            var created = json.readValue(first.body(), Reservations.Receipt.class);
            var replayed = json.readValue(retry.body(), Reservations.Receipt.class);
            assertEquals(new Reservations.Receipt(created.id(), book, true), replayed);
            assertEquals("1", client.send(request("/books/" + book).GET().build(), text).body());
            assertEquals(1, db.queryForObject("""
                SELECT count(*) FROM reservations r JOIN outbox o ON o.reservation_id = r.id
                WHERE r.book_id = ? AND r.reader = 'isha'
                """, Integer.class, book));
        } finally {
            db.update("DELETE FROM outbox WHERE reservation_id IN (SELECT id FROM reservations WHERE book_id=?)", book);
            db.update("DELETE FROM reservations WHERE book_id=?", book);
            db.update("DELETE FROM books WHERE id=?", book);
        }
    }
}

package dev.backendstack.lab;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
class ReservationApi {
    private final Books books;
    private final Reservations reservations;

    ReservationApi(Books books, Reservations reservations) {
        this.books = books;
        this.reservations = reservations;
    }

    @GetMapping("/csrf")
    String csrf(CsrfToken token) { return token.getToken(); }

    @GetMapping("/books/{book}")
    int availability(@PathVariable long book) {
        return books.findById(book).orElseThrow(() -> new ResponseStatusException(NOT_FOUND)).available();
    }

    @PostMapping("/books/{book}/reservations")
    ResponseEntity<Reservations.Receipt> reserve(Principal reader, @PathVariable long book,
            @RequestHeader("Idempotency-Key") UUID key) {
        var receipt = reservations.reserve(reader.getName(), book, key);
        return ResponseEntity.status(receipt.replay() ? OK : CREATED).body(receipt);
    }
}

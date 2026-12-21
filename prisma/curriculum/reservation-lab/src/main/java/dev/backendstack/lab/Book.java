package dev.backendstack.lab;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.data.repository.Repository;
import java.util.Optional;

@Entity
@Table(name = "books")
class Book {
    @Id
    private Long id;
    private int available;

    int available() { return available; }
}

interface Books extends Repository<Book, Long> {
    Optional<Book> findById(Long id);
}

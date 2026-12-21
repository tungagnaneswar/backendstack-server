# The last copy

This is a local learning project for Java 21, Spring Boot 3.5.14 and PostgreSQL 17. Use an empty disposable database. The tests reset all reservations and outbox rows in the lab database. Never supply an application database URL or real credentials.

The [project workbook](WORKBOOK.md) has 20 exercises, one per module. For a first session try pagination, the waiting list and the SQL stock check. For a debugging session try the HTTP retry, concurrency and outbox exercises.

## Start locally

Install Docker Compose, JDK 21 and Maven 3.9. Set LAB_DB_PASSWORD and LAB_READER_PASSWORD to distinct temporary passwords in your shell. Run the commands below in a POSIX shell or set the same variables with PowerShell's $env syntax.

```sh
docker compose up -d --wait db
export LAB_JDBC_URL=jdbc:postgresql://localhost:55439/reservation_lab_test
export LAB_DB_USER=postgres
mvn test
docker compose up --build api
```

ReservationTest checks the application through MockMvc. RetryHttpTest starts a temporary server and checks the complete HTTP exchange, including the login, session cookie and CSRF token.

The API uses the database inside the Compose network. To run outside Docker, use the same environment and run `mvn spring-boot:run` instead of the final command. Run tests while the API is stopped. The database service exposes a loopback port for the tests. The Compose credentials are only for this disposable lab.

## Reproduce a lost response

Open another terminal with the reader password set. If you ran the tests, stop the lab with `docker compose down` and start it again with `docker compose up --build api` for a fresh disposable database. Test runs can change book availability. Keep the CSRF token and session cookie together. With a new database, book 20 starts with two copies.

```sh
base=http://127.0.0.1:8080
token=$(curl -fsS -u "isha:$LAB_READER_PASSWORD" -c cookies.txt "$base/csrf")
key=3057c0de-7279-4664-8a3f-793f78b87e30
curl -i -u "isha:$LAB_READER_PASSWORD" -b cookies.txt -H "X-CSRF-TOKEN: $token" -H "Idempotency-Key: $key" -X POST "$base/books/20/reservations"
```

Repeat only the last command. Expect 201 then 200 with the same reservation ID. The replay flag changes. For another run, generate a different UUID before starting. Read GET /books/20 with the same credentials. One copy remains. Reuse the key for book 10 and expect 409. A fresh key represents a separate reservation. Delete the temporary cookie file after the exercise and stop the lab with `docker compose down`.

## Read the implementation in this order

1. Read schema.sql. Identify the constraint that protects retries and the check that guards stock.
2. Follow ReservationApi from the authenticated principal to Reservations.reserve. The body cannot supply a different reader.
3. Find the JDBC update and the transaction boundary. Predict what survives if you throw an unchecked exception just before the outbox insert. Test your prediction.
4. Compare the read-only Hibernate repository with the conditional SQL write. Verify the remaining stock from a new request.
5. Inspect ReservationTest. Run the concurrent test repeatedly. The barrier starts both calls together but cannot force every scheduling order.

The design assumes stable catalog rows, one copy per request, PostgreSQL READ COMMITTED and no deletion of successful reservation keys. Only successful requests are remembered. It records notification intent in the same transaction. Kafka delivery and Redis caching are follow-up exercises, not required services. For a portfolio, include an HTTP transcript, a diagram, one failing test before your fix, and the passing test after it. Never commit the credentials or cookies.

## Reference reading

- [Spring transaction boundaries](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html)
- [Spring Security CSRF tokens](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)
- [PostgreSQL 17 transaction isolation](https://www.postgresql.org/docs/17/transaction-iso.html)

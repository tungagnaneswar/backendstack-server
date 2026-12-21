# The last copy — a project workbook

Work in a private, disposable checkout and database. Keep one note per exercise with your prediction, the smallest experiment, the result and what you would change. Use synthetic data. Exclude credentials, cookies and tokens from all evidence.

Start with 1 and 5 for a first Java project. Start with 10, 11 and 12 to reproduce a retry. Tasks marked **Design** can be done on paper. Tasks marked **Extension** ask you to write code beyond the included service.

## 1. Core Java

**Extension.** Write `int pages(int books, int capacity)` for a catalog. Reject negative counts and nonpositive capacities. Handle `Integer.MAX_VALUE` books without adding capacity to the count. Check 0, 10, 11 and 2,147,483,647 books with capacity 10. Expected page counts are 0, 1, 2 and 214,748,365. Explain the remainder in one sentence.

## 2. Advanced Java

**Extension.** Read the immutable Receipt record. Put two receipts with the same ID and different replay flags into a HashSet. Predict the size. Then model a key containing only reader and request UUID. The receipt set should have two entries and the retry key set should have one. Explain why equality depends on what is being identified.

## 3. JVM and memory

Run the application locally. Find the correct lab process with `jcmd -l`. Take a 30-second recording with `jcmd <pid> JFR.start duration=30s filename=lab.jfr settings=profile` while repeatedly reading a book. Inspect it with `jfr summary lab.jfr`. Identify one thread or allocation event and its count. Explain why an allocation sample alone cannot establish a leak. Treat recordings as private and delete them after the experiment.

## 4. Concurrency

Read the barrier in ReservationTest. Before running it, draw both requests arriving while one copy remains. Run `mvn -Dtest=ReservationTest test`. Expect one creation and one conflict. A passing run covers the schedules observed. Explain why the conditional update still matters on another server.

## 5. Data structures and algorithms

**Extension.** Model a waiting list as an ArrayDeque and a set of active reader IDs. Enqueue 7, 2, 7, 5. Serve 7, then let 7 join again. The remaining order should be 2, 5, 7. Show the bug if you forget to remove a served reader from the set. State the extra space needed for n active readers.

## 6. Databases and SQL

After the replay in the README, query the disposable database.

```sql
SELECT b.id, b.available, count(r.id) AS receipts, count(o.reservation_id) AS intents
FROM books b
LEFT JOIN reservations r ON r.book_id = b.id
LEFT JOIN outbox o ON o.reservation_id = r.id
GROUP BY b.id, b.available
ORDER BY b.id;
```

Compare the row for book 20 before and after one new successful reservation and its retry. Availability should fall by one, receipts and intents should each increase by one. Explain why counting every joined row gives the wrong result for an untouched book.

## 7. JDBC

Find the update count in Reservations.reserve. Trace book 30 through the method with a fresh key. Explain why the insert can initially return an ID even though the transaction eventually rolls back. Check the failed key is absent afterwards. A gap in generated IDs does not prove data loss.

## 8. Hibernate and JPA

Start the lab with local environment variable `LOGGING_LEVEL_ORG_HIBERNATE_SQL=DEBUG`. Read one book and inspect the query Hibernate generated. Compare it with the conditional update in Reservations. Identify which layer issues each statement. Turn off verbose logging afterwards. Hibernate SQL logging alone cannot tell you how many statements JdbcTemplate issued.

## 9. Spring Core

Trace the constructor dependencies from ReservationApi to the database. Sketch where Spring can wrap the injected service with a transactional proxy. Predict what would happen if a controller created the service manually with `new`. Point to the rollback assertion that would reveal a lost transaction boundary.

## 10. Spring Boot

Compare application.properties with compose.yaml. Explain why the host uses localhost port 55439 and the API container uses db port 5432. Run the tests against an empty dedicated database. Record the HTTP port chosen by RetryHttpTest and why two independent test runs must use separate databases even with different HTTP ports.

## 11. Spring Security

Run `mvn -Dtest=RetryHttpTest test`. This uses an actual loopback HTTP connection. Follow the cookie jar from the token request to the POST. Compare with the negative cases in ReservationTest. Explain why a valid identity by itself is insufficient for this write. Never include authorization headers in your notes.

## 12. REST API engineering

Write a four-row contract table for a fresh reservation, an identical retry, the same key on a different existing book and a fresh key for book 30. Record status, stock delta and receipt ID when present. Check for 201, 200, 409 and 409 respectively. The last two requests should have no stock effect.

## 13. Testing Java backends

**Extension.** Add a test for two simultaneous calls with the same reader, book 20 and key. Reuse the barrier but supply a single shared UUID. Check the unordered statuses are 200 and 201, with one receipt, one intent and one copy remaining. Change just the second key and predict the new counts before running again.

## 14. Microservices

**Design.** An email service is unavailable for ten minutes. Draw the reservation transaction and a separate publisher reading committed outbox rows. Mark the exact point where a successful send followed by a crash could produce a duplicate. Choose an event ID that a recipient could remember.

## 15. Kafka and messaging

**Design.** Trace reservation IDs 40, 41, 40 through a consumer. Choose a partition key for per-book ordering and a separate identity for deduplication. Record which two events have effects. Explain what happens if the process stops after applying an effect but before confirming the offset. No broker is included.

## 16. Redis and caching

**Design.** A cached GET says one copy remains. Another reader reserves it before this reader posts. Draw a timeline with the stale read, the committed update and the second conditional write. Verify the final stock guard still rejects the second write. Propose an expiry and justify how long a stale display is tolerable. No Redis service is included.

## 17. Low-level design

**Extension.** Model a cancellation as a transition from active to cancelled. Write tests for the first cancellation, a repeated cancellation and another reader attempting cancellation. Only the first transition should restore a copy. Identify the fields that must change together before implementing an endpoint.

## 18. High-level system design

**Design.** Assume 80 reservations per second sustained for ten minutes while delivery is offline. Compute 48,000 pending intents. After recovery the publisher handles 120 per second while 80 new intents arrive each second. With no failures, the backlog drains in 1,200 seconds. Explain which assumption breaks first if delivery slows to 75 per second.

## 19. Docker, Kubernetes and CI/CD

**Design.** Trace the Docker build stages and find the runtime user. Draft a release sequence that runs both test classes against a temporary database, builds an immutable image and checks a read before shifting traffic. Identify a change that would make rolling back the application unsafe after a schema update. The supplied Compose file covers local development only.

## 20. Production debugging

**Design.** A simulated incident has 1.8 s of pool wait, 14 ms of SQL time and 25 ms of other work per request. Choose the first measurement to inspect and one result that would disprove your explanation. Compare with a second trace where SQL takes 1.8 s and pool wait is 14 ms. Write a five-line incident note with impact, evidence, cause to investigate, a reversible change and a check for recovery.

## What to share

Prepare a short README with one request flow, one failure reproduced, one passing regression test and one trade-off. Ask a peer to reproduce it in a fresh checkout using only your instructions. Keep the first step they found confusing as your next revision.

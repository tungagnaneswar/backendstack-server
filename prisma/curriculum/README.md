# BackendStack Java curriculum

The project follows a reader trying to reserve the last copy of a book. A beginner can run a single Java file. A working developer can start at the [reservation lab](reservation-lab/README.md), reproduce a timeout and explain why a retry must keep the same key. The [incident library](incidents.cjs) uses simulated evidence.

## PostgreSQL and MongoDB courses (release 10)

The [PostgreSQL course](postgresql.cjs) and [MongoDB course](mongodb.cjs) each add seven lessons and a five-question quiz. This brings the backend path to 22 modules and 160 lessons. Open `/courses/postgresql` or `/courses/mongodb` after installation. Both tracks use the existing catalog, completion and quiz APIs.

Run the PostgreSQL 17 examples in a single practice session so temporary tables survive between lessons. For MongoDB, use mongosh with an empty MongoDB 8.0 practice database. The application itself still uses PostgreSQL only.

The existing `content:install` command checks the release 06 marker and then installs the courses under `backendstack-10-database-courses`. On a release 06 installation it adds only the new courses and quizzes. Run `npm run content:verify` before deployment. Review the dry run and apply as described below.

## Coverage for release 06

There are 146 published lessons in the main path, including 58 pre-existing lessons. Of those, 35 were extended in place. Two React lessons stay available separately. The planning figures below show the expansion still needed to reach the original estimates. Each new lesson should teach an observable skill.

| Module | Published | Planning estimate | Next evidence to collect |
| --- | ---: | ---: | --- |
| Core Java | 60 | 60 | First-time learner runs the examples without hints |
| Advanced Java | 4 | 45 | API design exercises with negative compile tests |
| JVM and memory | 3 | 25 | Recorded JFR trace and retained object analysis |
| Concurrency | 3 | 35 | Repeatable contention and cancellation tests |
| Data structures and algorithms | 4 | 80 | Complexity comparisons on skewed inputs |
| Databases and SQL | 21 | 50 | Plans before and after an index change |
| JDBC | 3 | 15 | Reproduce a pool leak and confirm recovery |
| Hibernate and JPA | 3 | 45 | Query counts across fetch plans |
| Spring Core | 3 | 30 | Context tests for injection and proxy boundaries |
| Spring Boot | 5 | 70 | Configuration overrides and failure cases |
| Spring Security | 3 | 35 | Authorization tests with multiple readers |
| REST API engineering | 3 | 30 | Compatibility tests for changing response formats |
| Testing | 4 | 30 | Failure injection for partial writes |
| Microservices | 3 | 45 | Reproducible upstream failure and timeout budget |
| Kafka and messaging | 3 | 30 | Broker-backed replay and consumer lag lab |
| Redis and caching | 3 | 20 | Concurrent cache refill and expiry lab |
| Low-level design | 3 | 35 | Review competing state transition designs |
| High-level system design | 8 | 40 | Measured capacity assumptions |
| Docker, Kubernetes and CI/CD | 3 | 40 | Cluster rollout and rollback rehearsal |
| Production debugging | 4 | 35 | Sanitized incident traces with permission |
| **Total** | **146** | **795** | |

The 20 quizzes contain 67 decisions. The 122 written interview questions revisit the same concepts. The 10 new Java, DSA and SQL exercises contain 44 public test cases. Spring Boot and Hibernate review prompts use self-assessment. The downloadable Spring Boot project has a separate Maven integration suite.

## Install and verify

1. Follow the [base database guide](../design/README.md) for the initial catalog, voice questions and access controls. The importer expects the original 34 Java lesson slugs and existing roles. Use the migration connection with verified TLS. Keep the runtime role separate.
2. In the server repository, run `npm run content:verify` with both repositories installed. It exercises a disposable PGlite database, including a second install, authorization, progress, reports and quiz scoring. Run `npm run content:examples` with JDK 21 for the Java snippets and practice reference checks. Follow the project README for the separate PostgreSQL integration tests.
3. Back up the target. Run `npm run content:install` to rehearse in a transaction that rolls back. Check the results for both releases. To persist, run `npm run content:install -- --apply`. The first install includes the DDL in [learning.sql](learning.sql). The markers for release 06 (`backendstack-06-reservation-curriculum`) and release 10 make a repeat run a no-op. Never delete either marker or run learning.sql separately.
4. Deploy the API and matching client together. Check the homepage lesson count, the reservation download, a signed-in quiz retake and both administrator reports. An old client can read newly published lessons before it supports the new lab links or incident layouts.
5. Treat this release as a snapshot. Use a new reviewed migration for corrections after release. Preserve existing IDs, use new revisions for published practice tests, and create new quizzes when changing questions with recorded attempts. If recovery is needed, preserve learner work since the backup and rehearse a corrective migration on a restored copy.

## Publishing checklist

- Use [tracks.cjs](tracks.cjs) for module order and primary references. Each experiment needs a concrete input, a prediction, an observed output and an explanation. Include a failure case and a way to check a fix. Label simulated data. Avoid attributing exercises to employers without evidence.
- Check the course page, lesson navigation, related exercise, quiz and mobile layout. Keep links to the installed version. Rebuild the client archive from the lab directory with `jar --create --file ../../../../backendstack-client/public/labs/reservation-lab.zip --no-manifest .gitignore README.md WORKBOOK.md pom.xml Dockerfile compose.yaml src`. Exclude local credentials and build output.
- Ask a student to run the integer division example, solve the pagination exercise and explain the maximum input. Ask a developer to replay a reservation with the same key, check the outbox and prove concurrent calls cannot oversell the last copy. Record where either person first needs help. Treat proposed activities as untested until actual participants complete them.
- Review corrections and the 28-day report weekly. Visits count signed-in reading only. They are deduplicated by account, lesson and UTC date. A completed learner and lesson pair can include a completion before the window. An open pair can represent someone still learning. Check feedback before inferring a cause. Do not report historical retention from the first release or count repeat submissions as unique learners.

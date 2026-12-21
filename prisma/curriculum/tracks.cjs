'use strict';

// Ordering here also determines the next module in the reservation project.
const tracks = [
  ['java','Core Java','Beginner','Write your first program, model a book and take one request through a Spring service.','Java 21,Objects,Collections,JVM','https://dev.java/learn/'],
  ['advanced-java','Advanced Java','Intermediate','Build predictable collection pipelines and APIs for a busy library.','Generics,Streams,Records,Optional','https://dev.java/learn/'],
  ['jvm','JVM and memory','Intermediate','Separate allocation, retention and runtime pauses using evidence from a running JVM.','Heap,GC,JFR,Memory','https://docs.oracle.com/en/java/javase/21/troubleshoot/'],
  ['concurrency','Concurrency in Java','Intermediate','Reproduce a race for the last copy and control how many requests reach the database.','Threads,Atomics,Locks,Virtual threads','https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html'],
  ['dsa','Data structures and algorithms','Beginner','Choose a data structure by measuring the work behind a library operation.','Queues,Maps,Sorting,Graphs','https://dev.java/learn/api/collections-framework/'],
  ['databases','Databases & SQL','Beginner','Design the library schema, run queries and protect stock with PostgreSQL transactions.','PostgreSQL 17,SQL,Indexes,Transactions','https://www.postgresql.org/docs/17/'],
  ['jdbc','JDBC','Intermediate','Follow a SQL statement from a Java method to a PostgreSQL connection and back.','Prepared statements,Pools,Transactions','https://jdbc.postgresql.org/documentation/'],
  ['hibernate','Hibernate and JPA','Intermediate','Map a book, trace the SQL Hibernate emits and diagnose expensive reads.','Entities,Fetching,Versioning,Persistence context','https://docs.hibernate.org/orm/6.6/introduction/html_single/'],
  ['spring-core','Spring Core','Intermediate','Wire the reservation service and learn where proxies change its behavior.','Beans,Dependency injection,Proxies','https://docs.spring.io/spring-framework/reference/core/beans.html'],
  ['spring-boot','Spring Boot','Intermediate','Run the reservation project, trace a request and prove what commits on failure.','Spring Boot 3.5,MVC,Configuration,Transactions','https://docs.spring.io/spring-boot/3.5/reference/'],
  ['spring-security','Spring Security','Intermediate','Bind reservations to authenticated readers and verify access boundaries.','Authentication,Authorization,CSRF','https://docs.spring.io/spring-security/reference/servlet/authorization/authorize-http-requests.html'],
  ['rest','REST API engineering','Intermediate','Specify errors, retries and history pages so clients can recover safely.','HTTP,Idempotency,Pagination','https://www.rfc-editor.org/rfc/rfc9110.html'],
  ['testing','Testing Java backends','Intermediate','Prove the behavior of a service with JUnit, Mockito and PostgreSQL integration tests.','JUnit,Mockito,Testcontainers,MockMvc','https://docs.spring.io/spring-boot/3.5/reference/testing/spring-boot-applications.html'],
  ['microservices','Microservices','Advanced','Decide when to split notifications and how to recover when delivery fails.','Outbox,Sagas,Timeouts','https://microservices.io/patterns/data/transactional-outbox.html'],
  ['kafka','Kafka and messaging','Advanced','Trace an event from the outbox to a consumer that may receive it twice.','Partitions,Offsets,Delivery','https://kafka.apache.org/41/design/design/'],
  ['redis','Redis and caching','Intermediate','Speed up catalog reads without letting a stale cache sell a missing copy.','Cache aside,TTL,Invalidation','https://redis.io/docs/latest/develop/use-cases/cache-aside/'],
  ['lld','Low-level design','Intermediate','Design small objects around library rules and isolate changing business policy.','Composition,Interfaces,Invariants','https://dev.java/learn/'],
  ['system-design','High-level system design','Advanced','Estimate capacity, choose consistency boundaries and plan for a dependency outage.','Capacity,Availability,Replication','https://sre.google/sre-book/handling-overload/'],
  ['devops','Docker, Kubernetes and CI/CD','Intermediate','Package the service, separate startup from readiness and plan a reversible release.','Docker,Kubernetes,CI/CD','https://kubernetes.io/docs/concepts/configuration/liveness-readiness-startup-probes/'],
  ['production','Production debugging','Advanced','Investigate slow requests, memory growth, duplicate events and failed deployments.','Logs,Metrics,Tracing,Incident response','https://sre.google/sre-book/monitoring-distributed-systems/'],
];
module.exports = tracks.map(([slug,title,level,description,tags,reference],index) =>
  ({slug,title,level,description,tags:tags.split(','),reference,position:index+1}));

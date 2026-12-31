-- PostgreSQL 15+. Apply after the voice catalog, 010, onboarding and UUID migrations.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL search_path = public, pg_catalog;

CREATE TABLE IF NOT EXISTS knowledge_documents (
  slug text PRIMARY KEY, title text NOT NULL, url text NOT NULL CHECK (url LIKE 'https://%'),
  published boolean NOT NULL DEFAULT false
);
CREATE TABLE IF NOT EXISTS knowledge_chunks (
  slug text PRIMARY KEY, document text NOT NULL REFERENCES knowledge_documents,
  topic text NOT NULL, body text NOT NULL, reviewed_at timestamptz
);
CREATE INDEX IF NOT EXISTS knowledge_topic ON knowledge_chunks(topic);
CREATE TABLE IF NOT EXISTS question_rubrics (
  question_id uuid PRIMARY KEY REFERENCES interview_questions ON DELETE CASCADE,
  topic text NOT NULL, track text NOT NULL, scenario text NOT NULL,
  foundation text NOT NULL, challenge text NOT NULL, hint text NOT NULL,
  acceptable text NOT NULL, misconception text NOT NULL
);
GRANT SELECT ON knowledge_documents, knowledge_chunks, question_rubrics TO backendstack_app;

-- Keep the existing turns contract for other interview types.
ALTER TABLE interview_turns DROP CONSTRAINT IF EXISTS interview_turns_score_check;
ALTER TABLE interview_turns ADD CONSTRAINT interview_turns_score_check CHECK (score BETWEEN 0 AND 100);
CREATE TABLE IF NOT EXISTS interview_evaluations (
  session_id uuid PRIMARY KEY REFERENCES interview_sessions ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  topic text NOT NULL, level text NOT NULL, score int NOT NULL CHECK(score BETWEEN 0 AND 100),
  engine text NOT NULL, report jsonb NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS evaluation_history ON interview_evaluations(user_id,topic,created_at DESC);
CREATE TABLE IF NOT EXISTS interview_feedback (
  session_id uuid PRIMARY KEY REFERENCES interview_evaluations ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  rating text NOT NULL CHECK (rating IN ('helpful','too_easy','too_hard','incorrect','audio')),
  created_at timestamptz NOT NULL DEFAULT now()
);
DO $$
DECLARE tbl text;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['interview_evaluations','interview_feedback'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tbl);
    EXECUTE format('DROP POLICY IF EXISTS owned_round ON %I',tbl);
    EXECUTE format('CREATE POLICY owned_round ON %I TO backendstack_app
      USING (user_id=(SELECT bs.actor()))
      WITH CHECK (user_id=(SELECT bs.actor()) AND EXISTS
        (SELECT FROM interview_sessions s WHERE s.id=session_id AND s.user_id=bs.actor() AND s.mode=''voice''))',tbl);
    EXECUTE format('GRANT SELECT, INSERT ON %I TO backendstack_app',tbl);
  END LOOP;
END $$;

-- Derive history so deleting a session also removes its effect on personalization.
CREATE OR REPLACE VIEW user_skill_mastery WITH (security_invoker=true) AS
 SELECT user_id,topic,count(*) AS attempts, round(avg(score)) AS mean_score, max(created_at) AS last_attempt
 FROM (SELECT *,row_number() OVER (PARTITION BY user_id,topic ORDER BY created_at DESC, session_id) AS rn
       FROM interview_evaluations WHERE engine IN ('openai','gemini')) e
 WHERE rn<=5 GROUP BY user_id,topic;
CREATE OR REPLACE VIEW user_weaknesses WITH (security_invoker=true) AS
 SELECT user_id,topic,jsonb_array_elements_text(report->'missedKeyPoints') AS point
 FROM (SELECT DISTINCT ON (user_id,topic) * FROM interview_evaluations
       WHERE engine IN ('openai','gemini') ORDER BY user_id,topic,created_at DESC,session_id) e;
GRANT SELECT ON user_skill_mastery,user_weaknesses TO backendstack_app;

INSERT INTO knowledge_documents VALUES
 ('jpa','Jakarta Persistence · Locking','https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-spec-3.2',true),
 ('pg','PostgreSQL · Explicit locking','https://www.postgresql.org/docs/current/explicit-locking.html',true),
 ('spring','Spring · Synchronized caching','https://docs.spring.io/spring-framework/reference/integration/cache/annotations.html',true),
 ('trees','OpenJDK · Balanced trees','https://openjdk.org/jeps/180',true),
 ('map','Java · ConcurrentHashMap','https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ConcurrentHashMap.html',true)
ON CONFLICT DO NOTHING;
INSERT INTO knowledge_chunks VALUES
 ('version','jpa','locking','Optimistic checks detect stale versions at update, flush or commit. Start a new transaction and reconsider the decision after a conflict.',now()),
 ('write-lock','pg','locking','FOR UPDATE blocks conflicting writers and lockers until transaction end. Ordinary snapshot reads can still proceed.',now()),
 ('cache','spring','stampede','Synchronized cache loading delegates coordination for a key to the cache provider. Check the scope across instances before assuming cluster-wide coordination.',now()),
 ('tree','trees','collisions','Heavy collisions can lead to balanced tree bins in OpenJDK. Comparable keys can help order ties. Avoid promising logarithmic lookup for every possible key.',now()),
 ('merge','map','counters','A separate get and put can lose increments. ConcurrentHashMap.merge combines the update atomically for one key. Keep remapping functions short.',now()),
 ('adder','map','counters','ConcurrentHashMap with LongAdder counters supports high update rates. A running sum during updates is not an atomic snapshot.',now()),
 ('deadlock','pg','deadlocks','Acquiring locks in consistent order reduces cycles. PostgreSQL aborts a deadlock victim. Retry the transaction with bounded attempts.',now()),
 ('sync','spring','loading','Spring Cacheable with sync enabled can coordinate concurrent loads of the same key if supported by the provider. Different keys may proceed independently.',now())
ON CONFLICT DO NOTHING;

INSERT INTO interview_questions(position, category,question,answer,voice_points,is_published)
SELECT n,cat,q,a,p,true FROM (VALUES
 (4,'Java · Concurrent counters','Two workers increment the same request counter in a ConcurrentHashMap. Why might the total be low?',
 'A get followed by put can overwrite another increment. Use merge with a short addition function for an atomic update per key. Test with concurrent workers and check the total after joining them.',
 ARRAY['Lost update between get and put','Atomic increment per key','Concurrent test of final total']),
 (5,'PostgreSQL · Transfers','Two transfers lock the same accounts in opposite order. How would you handle the deadlock?',
 'Lock accounts in stable ID order inside one transaction. On a deadlock roll back and retry the entire transaction with a limit. Keep external side effects outside the retry loop.',
 ARRAY['Consistent lock order','Rollback and retry entire transaction','Bound retries']),
 (6,'Spring · Cache loading','A slow product lookup runs twenty times for the same cold key. How would you coordinate loading in Spring?',
 'Try Cacheable with sync enabled on a supported provider. Verify coordination across instances and test concurrent requests for one cold key while counting actual loads.',
 ARRAY['Synchronized cache loading','Check provider support across instances','Concurrent cold key test'])
) AS r(n,cat,q,a,p) WHERE NOT EXISTS (SELECT FROM interview_questions WHERE question=q)
 AND NOT EXISTS (SELECT FROM _migrations WHERE filename='backendstack-015-adaptive-voice');

INSERT INTO question_rubrics
SELECT id,topic,track,scenario,foundation,challenge,hint,acceptable,misconception
FROM interview_questions JOIN (VALUES
 ('Can you explain the difference between optimistic and pessimistic locking,%','locking','databases',
 'Two customers try to reserve the last seat. How would you choose between optimistic and pessimistic locking?',
 'Walk me through the second request when both customers saw the seat available.',
 'During a flash sale, which cost would make you switch approaches?',
 'Trace the two transactions from read to commit.','Conditional updates or version checks with conflict handling.','A row lock blocks every ordinary read.'),
 ('How would you design a caching strategy for a high-traffic%','stampede','system-design',
 'A popular match starts and one hot cache key expires across your fleet. How would you protect the database?',
 'What happens when a hundred requests miss the same key together?',
 'What happens if the worker refreshing the value dies?',
 'Think about who does the work and what the other callers see.','Single flight, bounded stale serving or early refresh with explicit limits.','TTL jitter alone coordinates concurrent loads of one hot key.'),
 ('Walk me through how a HashMap handles collisions%','collisions','practice',
 'A Java service slows down when many keys share a hash. How does HashMap find the right entry?',
 'What distinguishes two keys in the same bucket?',
 'How does the cost change if keys with identical hashes cannot be ordered?',
 'Separate the bucket lookup from the key comparison.','Explain equality, chains and conditional tree bins.','A matching hash always implies equal keys.'),
 ('Two workers increment the same request counter%','counters','java',
 'Your Java metrics service loses requests under load despite using ConcurrentHashMap. How would you fix the counter?',
 'Can you trace two workers starting from a count of ten?',
 'How would you test your fix under contention?',
 'Think about which operations happen as one step.','Atomic merge, compute, AtomicLong or a suitable LongAdder with lifecycle caveats.','Two thread-safe operations are always atomic together.'),
 ('Two transfers lock the same accounts%','deadlocks','databases',
 'Your bank sees a deadlock when Alice and Bob transfer money to each other simultaneously. How would you prevent it?',
 'Which resource is each transfer waiting for?',
 'How do you retry safely if a notification has already been sent?',
 'Draw the order each transfer visits both accounts.','Ordered locking with bounded transaction retries.','Retry only the failed statement after abort.'),
 ('A slow product lookup runs twenty times%','loading','java',
 'A Spring sale page overwhelms your catalog service on cold starts. How would you coordinate requests for the same product?',
 'How many loads should run for a single cold product?',
 'How would you verify the behavior across three application instances?',
 'Check the boundary where the load is coordinated.','Provider synchronization or explicit per-key coordination.','All local synchronization works across servers.')
) AS r(pattern,topic,track,scenario,foundation,challenge,hint,acceptable,misconception)
 ON question LIKE pattern WHERE cardinality(voice_points)>0 ON CONFLICT DO NOTHING;
INSERT INTO _migrations(filename) VALUES ('backendstack-015-adaptive-voice') ON CONFLICT DO NOTHING;
COMMIT;

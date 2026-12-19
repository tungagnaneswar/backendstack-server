-- Empty voice_points distinguishes reader entries from voice practice.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE public.interview_questions
  ADD COLUMN IF NOT EXISTS voice_points text[] NOT NULL DEFAULT '{}';

INSERT INTO public.interview_questions (category, question, answer, voice_points, position, is_published)
SELECT item.category, item.question, item."suggestedAnswer", item."expectedKeyPoints", item.position, true
FROM jsonb_to_recordset($prompts$
[
  {
    "position": 1,
    "id": "q-1",
    "category": "Java Core & Concurrency",
    "question": "Can you explain the difference between optimistic and pessimistic locking, and when would you prefer one over the other?",
    "expectedKeyPoints": [
      "Pessimistic locking locks records upfront to prevent concurrent modifications.",
      "Optimistic locking allows concurrent reads and checks version numbers before commit.",
      "Optimistic locking is ideal for read-heavy systems with low contention.",
      "Pessimistic locking prevents costly conflict rollbacks in high-contention write scenarios."
    ],
    "suggestedAnswer": "Pessimistic locking assumes conflicts are frequent and acquires a lock upfront, preventing other transactions from accessing the resource. In contrast, optimistic locking assumes conflicts are rare; it allows concurrent reads and only verifies a version number or timestamp at commit time. Optimistic locking is preferred in read-heavy applications with low collision rates, whereas pessimistic locking is better when write conflicts are severe."
  },
  {
    "position": 2,
    "id": "q-2",
    "category": "System Design & Architecture",
    "question": "How would you design a caching strategy for a high-traffic microservices application to prevent cache stampedes?",
    "expectedKeyPoints": [
      "Use distributed caching like Redis with a multi-tier local in-memory cache.",
      "Implement probabilistic early expiration (XFetch) or mutex locks for cache misses.",
      "Use pre-warming and randomized TTL jitter to prevent simultaneous expiry."
    ],
    "suggestedAnswer": "To prevent cache stampedes in microservices, I use a layered strategy: first, introduce jitter into TTLs so keys don't expire simultaneously. Second, implement a distributed mutex (like Redlock) so only one worker recalculates the cache while others wait or serve slightly stale data. Third, utilize probabilistic early recomputation to refresh hot keys asynchronously before they formally expire."
  },
  {
    "position": 3,
    "id": "q-3",
    "category": "Data Structures & Algorithms",
    "question": "Walk me through how a HashMap handles collisions internally in Java 8 and beyond.",
    "expectedKeyPoints": [
      "Computes hash code and uses bucket array indexing via bitwise AND.",
      "Collisions initially use a singly linked list in the bucket.",
      "Treeifies into a Red-Black Tree once bucket length exceeds TREEIFY_THRESHOLD (8) and table size >= 64.",
      "Improves worst-case lookup from O(n) to O(log n)."
    ],
    "suggestedAnswer": "In Java 8+, HashMap calculates hash(key) to find the bucket index. When collisions occur, entries are chained in a linked list. However, if any bucket exceeds 8 entries and the total capacity is at least 64, that bucket is converted from a linked list into a balanced Red-Black tree. This reduces worst-case search complexity from O(n) to O(log n)."
  }
]
$prompts$::jsonb) AS item(category text, question text, "suggestedAnswer" text, "expectedKeyPoints" text[], position int)
WHERE NOT EXISTS (SELECT 1 FROM public._migrations WHERE filename = 'backendstack-04-voice-prompts')
  AND NOT EXISTS (SELECT 1 FROM public.interview_questions WHERE question = item.question);

INSERT INTO public._migrations(filename) VALUES ('backendstack-04-voice-prompts') ON CONFLICT DO NOTHING;
COMMIT;

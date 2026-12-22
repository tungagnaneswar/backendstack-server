'use strict';

module.exports = {
  slug: 'postgresql',
  title: 'PostgreSQL',
  description: 'Manage stock across library branches with composite keys, upserts, window functions, JSONB and transactions.',
  tags: ['PostgreSQL 17', 'SQL', 'Window functions', 'JSONB', 'Transactions'],
  level: 'Intermediate',
  position: 21,
  language: 'sql',
  lessons: [
    {
      slug: 'branch-stock',
      title: 'Give each branch its own stock count',
      description: 'Model one row per book and branch in a temporary table.',
      concept: 'What identifies a shelf?',
      intro: `Both East and West carry book 7. A primary key on book_id alone would reject the second branch. A **composite primary key** lets each branch carry many titles while keeping exactly one count for each pair that appears.

Open a fresh PostgreSQL 17 practice session in psql or pgAdmin. Use the same connection for all seven lessons. Temporary tables disappear when you disconnect. To start over, reconnect and run this setup again. If SELECT is new to you, start with [Databases & SQL](/courses/databases/introduction-to-sql-databases).`,
      task: 'Predict the number of rows and the number of copies for book 7 before running the query.',
      code: `CREATE TEMP TABLE stock (
  book_id integer,
  branch text,
  available integer NOT NULL CHECK (available >= 0),
  PRIMARY KEY (book_id, branch)
);

INSERT INTO stock VALUES
  (7, 'East', 1), (7, 'West', 0), (9, 'East', 3);

SELECT book_id, count(*) AS branches, sum(available) AS copies
FROM stock GROUP BY book_id ORDER BY book_id;`,
      review: `Book 7 has two branches and one available copy. Book 9 has one branch and three copies. The zero at West records a title that the branch carries even though it has run out.

Try adding WHERE available > 0 before GROUP BY. The branch count for book 7 falls to one. Use the original query for a coverage report and the filtered version for a pickup list. The CHECK rejects negative counts and NOT NULL closes the gap left by an unknown count.`,
      reference: 'ddl-constraints',
    },
    {
      slug: 'stock-upsert',
      title: 'Replay a stock import with ON CONFLICT',
      description: 'Apply the same absolute count twice and distinguish a snapshot from a delivery.',
      concept: 'The scanner sends the same file twice',
      intro: `West reports two copies of book 7 after a shelf audit. The number is the total on the shelf. Adding two on each retry would invent copies. Use the pair from [the setup](/courses/postgresql/branch-stock) to decide which row the report can replace.

Inside ON CONFLICT DO UPDATE, **EXCLUDED** holds the proposed row. The table name refers to the stored row. RETURNING lets the caller inspect the result of each write.`,
      task: 'Run both attempts in one transaction. Predict the second count. ROLLBACK restores the original shelf.',
      code: `BEGIN;
INSERT INTO stock VALUES (7, 'West', 2)
ON CONFLICT (book_id, branch) DO UPDATE
SET available = EXCLUDED.available
RETURNING available;

INSERT INTO stock VALUES (7, 'West', 2)
ON CONFLICT (book_id, branch) DO UPDATE
SET available = EXCLUDED.available
RETURNING available;
ROLLBACK;`,
      review: `Both statements return 2. Change both assignments to stock.available + EXCLUDED.available and repeat. The second result becomes 4.

A delivery of two new copies really does need addition. Give each delivery a unique receipt and apply its increment only when you first record that receipt. Even an absolute count can overwrite a later sale if a stale file arrives. Compare source versions when reports can arrive out of order.`,
      reference: 'sql-insert',
    },
    {
      slug: 'branch-ranking',
      title: 'Rank pickup branches for every title',
      description: 'Keep each branch visible while calculating a per-book rank and total.',
      concept: 'Return a ranked list with a total',
      intro: `A reader wants the best pickup location and a fallback. GROUP BY book_id collapses the pair of rows for book 7. A **window function** lets each row look at its peers while keeping the branch name.

PARTITION BY starts a new calculation for each title. The ordering inside row_number chooses the best branch, with alphabetical order breaking equal counts. The final ORDER BY controls how the client receives the rows.`,
      task: 'Use the original stock table. Which row gets rank one for book 9? Will West see a total of zero?',
      code: `SELECT book_id, branch, available,
  row_number() OVER (
    PARTITION BY book_id ORDER BY available DESC, branch
  ) AS pickup_rank,
  sum(available) OVER (PARTITION BY book_id) AS total
FROM stock
ORDER BY book_id, pickup_rank;`,
      review: `East and West rank first and second for book 7. Both show a total of 1. East ranks first again for book 9 with a total of 3.

To return one option per book, wrap the query in a subquery and filter on pickup_rank = 1 and available > 0 outside it. Filtering on the window alias in the same SELECT's WHERE fails because the window calculation comes later.`,
      reference: 'tutorial-window',
    },
    {
      slug: 'edition-jsonb',
      title: 'Search optional edition details with JSONB',
      description: 'Test a nested array for membership and distinguish missing metadata from a negative answer.',
      concept: 'Some editions have accessibility metadata',
      intro: `A publisher can supply a list of accessible formats, an audio duration or neither. Keep the book identifier in a typed column. Put the variable attributes in **jsonb** so the importer can accept a new field without changing the table.

The containment operator @> checks whether a JSON value includes the requested structure. The ? operator below checks whether a top-level key exists. Predict how a missing formats field differs from an empty array.`,
      task: 'Run the query as written, then replace the empty object with an object containing an empty formats array.',
      code: `WITH editions(id, details) AS (
  VALUES (7, '{"formats":["audio","braille"]}'::jsonb),
         (9, '{}'::jsonb)
)
SELECT id, details ? 'formats' AS reported,
       details @> '{"formats":["audio"]}' AS audio
FROM editions ORDER BY id;`,
      review: `Book 7 returns true twice. Book 9 returns false twice. With {"formats":[]} the second row becomes true, false. A missing field means the publisher has yet to tell us. An empty list can mean the publisher checked and found no formats.

Use both flags when the interface needs an “unknown” state. Keep stock in its integer column so a malformed publisher record cannot bypass the inventory check.`,
      reference: 'datatype-json',
    },
    {
      slug: 'active-holds',
      title: 'Keep history and prevent duplicate holds',
      description: 'Use a partial unique index to enforce one open hold per reader and book.',
      concept: 'Decide which rows compete',
      intro: `Maya can reserve the same book again after collecting it. UNIQUE on reader and book_id would prevent that second visit. A **partial unique index** enforces the rule only among rows satisfying a predicate. Here a missing closed_on date means the hold is still open.

The first insert attempts a closed hold and an open hold for the same pair. The next tries to create a second open hold. Predict which IDs will be returned.`,
      task: 'Run the transaction once. The index and table disappear at rollback, so you can change the final reader and repeat.',
      code: `BEGIN;
CREATE TEMP TABLE holds (
  id integer PRIMARY KEY, reader text NOT NULL,
  book_id integer NOT NULL, closed_on date
);
CREATE UNIQUE INDEX one_open_hold ON holds (reader, book_id)
WHERE closed_on IS NULL;

INSERT INTO holds VALUES
  (1, 'Maya', 7, DATE '2026-04-01'), (2, 'Maya', 7, NULL)
RETURNING id;
INSERT INTO holds VALUES (3, 'Maya', 7, NULL)
ON CONFLICT (reader, book_id) WHERE closed_on IS NULL
DO NOTHING RETURNING id;
ROLLBACK;`,
      review: `The first write returns IDs 1 and 2. The last write returns no rows. ID 1 never enters the partial index, while ID 2 already occupies Maya's open slot. Changing the final reader to Ravi lets ID 3 through.

This rule allows two different readers to hold the same title. To handle the last copy you still need to check stock at the moment of reservation.`,
      reference: 'indexes-partial',
    },
    {
      slug: 'pickup-plan',
      title: 'Measure a pickup query with EXPLAIN',
      description: 'Compare scans and sorting before and after adding a partial index.',
      concept: 'Make the plan worth measuring',
      intro: `With three shelves PostgreSQL may read the entire table even when a useful index exists. Generate 10,000 sample rows inside a transaction. Only one in ten has stock. The page asks for the first five available titles at East in ID order.

ANALYZE updates the planner statistics. EXPLAIN ANALYZE actually runs the query. Look for the scan type, a separate Sort node and the number of rows removed by the filter.`,
      task: 'Compare both plans. Record the work done under Limit before looking at elapsed time.',
      code: `BEGIN;
INSERT INTO stock
SELECT n, 'East', (n % 10 = 0)::integer
FROM generate_series(100, 10099) AS n;
ANALYZE stock;
EXPLAIN (ANALYZE, BUFFERS)
SELECT book_id FROM stock
WHERE branch = 'East' AND available > 0
ORDER BY book_id LIMIT 5;

CREATE INDEX pickup ON stock (branch, book_id)
WHERE available > 0;
ANALYZE stock;
EXPLAIN (ANALYZE, BUFFERS)
SELECT book_id FROM stock
WHERE branch = 'East' AND available > 0
ORDER BY book_id LIMIT 5;
ROLLBACK;`,
      review: `Both queries return IDs 7, 9, 100, 110 and 120 when run without EXPLAIN. The primary key already provides book order, but its scan may discard empty shelves. The new index groups in-stock books by branch and then ID. A scan can stop after finding five matches.

Plans vary. If PostgreSQL chooses the same plan, check the estimated rows and repeat with a larger sample. Change the condition to available >= 0 and the partial index alone can no longer answer the question. Every stock change can also add or remove an index entry.`,
      reference: 'using-explain',
    },
    {
      slug: 'reserve-and-record',
      title: 'Reserve the last copy and issue one receipt',
      description: 'Pass the result of a guarded update to a receipt insert in one statement.',
      concept: 'Make the receipt depend on a successful claim',
      intro: `East has one copy of book 7. Maya and Ravi both saw it in search. A check in Java can be stale before the write reaches the database. Put the condition in UPDATE and let RETURNING feed the next step.

A data-modifying **common table expression** names the rows changed by the update. INSERT SELECT consumes only those rows. A failed insert rolls back the statement, including the stock change.`,
      task: 'Run these two requests in order using the temporary stock from lesson one. Predict the second receipt and the final count before rollback.',
      code: `BEGIN;
CREATE TEMP TABLE receipts (reader text, book_id integer);
WITH claimed AS (
  UPDATE stock SET available = available - 1
  WHERE book_id = 7 AND branch = 'East' AND available > 0
  RETURNING book_id
)
INSERT INTO receipts SELECT 'Maya', book_id FROM claimed;

WITH claimed AS (
  UPDATE stock SET available = available - 1
  WHERE book_id = 7 AND branch = 'East' AND available > 0
  RETURNING book_id
)
INSERT INTO receipts SELECT 'Ravi', book_id FROM claimed;

SELECT reader, book_id, available FROM receipts
JOIN stock USING (book_id) WHERE branch = 'East';
ROLLBACK;`,
      review: `You get one row with Maya, 7 and 0. Ravi's update returns an empty set, so his insert writes nothing. Reverse the names and Ravi wins. This sequential exercise checks the condition. Separate sessions cannot share these temporary tables.

A lost response still leaves a retry ambiguous. To replay a successful receipt, store a unique request key and check it before claiming more stock. Explore [the reservation lab](/courses/spring-boot/start-lab), compare [MongoDB's conditional update](/courses/mongodb/claim-a-copy) or take the [PostgreSQL quiz](/quizzes).`,
      reference: 'queries-with',
    },
  ],
  quiz: [
    ['Which key lets East and West each store one count for book 7?', ['book_id alone', 'The pair (book_id, branch)', 'branch alone'], 1, 'Each pair identifies a shelf. Either column alone would rule out other valid shelves.'],
    ['An audit reports a total of 5 twice. Which update preserves the report?', ['Set the stored count to EXCLUDED.available', 'Add EXCLUDED.available each time', 'Keep the larger of old and new counts'], 0, 'An absolute count can decrease. Assign the reported value to make a repeated snapshot harmless.'],
    ['Which expression shows total stock for a title on every branch row?', ['count(*) OVER ()', 'row_number() OVER (ORDER BY branch)', 'sum(available) OVER (PARTITION BY book_id)'], 2, 'Partitioning limits the sum to one title while keeping the individual branch rows.'],
    ['A reader can have many closed holds and one open hold per book. Which index enforces this?', ['A unique index on reader', 'A unique index on reader and book_id where closed_on is null', 'An ordinary index on book_id'], 1, 'Only open rows participate in the uniqueness check.'],
    ['The guarded UPDATE claims zero copies. How many rows does INSERT SELECT from its RETURNING result insert?', ['Zero', 'One with null values', 'One per existing receipt'], 0, 'The common table expression supplies no rows, so the insert has no input.'],
  ],
};

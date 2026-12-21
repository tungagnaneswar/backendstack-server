'use strict';
const exercises = [];

function add(track, id, title, difficulty, lesson, topics, task, constraints, hints, starter, answer, tests, explanation) {
  const sql = track === 'sql';
  const [schema,query] = sql ? starter.split('\n-- start\n') : ['',starter];
  const examples = tests.slice(0,2).map(([name,input,expected,why]) => ({
    input, output: sql ? JSON.stringify(expected) : expected, explanation: why,
  }));
  exercises.push({
    track,id,title,difficulty,topics,task,examples,description:sql ? schema+'\n\n'+constraints : constraints,
    constraints:[constraints],hints,starter:sql ? '-- '+schema+'\n'+query : starter+' {\n    throw new UnsupportedOperationException();\n}',
    solution:explanation+'\n\n'+answer,reference_code:sql?null:answer,kind:sql?'sql':'java',
    resource:'/courses/'+lesson, answer,
    checks:tests.map(([name,input,expected])=>({name,input:sql ? 'DROP TABLE IF EXISTS '+schema.split(' ')[2].split('(')[0]+'; '+schema+' '+input:input,expected})),
  });
}

add('java','lab-pages','Count pages without overflow','Easy','java/integer-division',['Arithmetic','Pagination'],
  'Return the number of non-empty pages needed for all books. Return zero for an empty catalog.',
  '0 <= books <= 2147483647. Size is a positive int. Avoid overflowing the numerator.',
  ['Count the full pages first.','Only a nonzero remainder needs one more page.'],
  'static int pages(int books, int size)',
  'static int pages(int books, int size) { return books / size + (books % size == 0 ? 0 : 1); }',
  [['Partial page','pages(21,10)','3','Two pages fill and one book remains.'],['Exact fit','pages(20,10)','2','There is no partial page.'],['Empty','pages(0,5)','0'],['Maximum','pages(Integer.MAX_VALUE,2)','1073741824']],
  'The quotient fits in an int. If an extra page is needed the divisor is at least two. Time and space are constant.');
add('java','lab-available','Choose the first branch with stock','Easy','java/arrays-loops-methods',['Arrays','Search'],
  'Return the first zero-based position with enough available copies. Return -1 for an invalid request or when no branch qualifies.',
  'Stock is a non-null array of up to 100000 nonnegative counts. Requested copies must be positive. Do not mutate stock.',
  ['Reject nonpositive requests first.','Stop when a count is at least the request.'],
  'static int branch(int[] stock, int copies)',
  'static int branch(int[] stock, int copies) { if(copies > 0) for(int i=0;i<stock.length;i++) if(stock[i]>=copies) return i; return -1; }',
  [['Exact match','branch(new int[]{0,2,4},2)','1','The second branch has exactly two.'],['Missing','branch(new int[]{0,1},2)','-1','No branch can supply two.'],['Zero quantity','branch(new int[]{2},0)','-1'],['Empty','branch(new int[]{},1)','-1'],['First','branch(new int[]{3,4},1)','0']],
  'A left-to-right scan returns the earliest qualifying position. O(n) time and O(1) extra space.');
add('java','lab-replay','Classify a retried reservation','Medium','rest/create-contract',['Idempotency','Equality'],
  'Return 201 for an unused key, 200 for a retry of the same book and 409 for a different book. The map belongs to one authenticated reader.',
  'Keys are non-null strings. Values are positive Long IDs. The map is read-only. This exercise classifies an existing snapshot.',
  ['Look up the key once.','Compare numeric IDs by value.'],
  'static int classify(Map<String,Long> seen, String key, long book)',
  'static int classify(Map<String,Long> seen, String key, long book) { Long old = seen.get(key); return old == null ? 201 : old.longValue() == book ? 200 : 409; }',
  [['New key','classify(Map.of(),"r1",10L)','201','There is no earlier receipt.'],['Retry','classify(Map.of("r1",10L),"r1",10L)','200','The reader and book match.'],['Different book','classify(Map.of("r1",10L),"r1",20L)','409'],['Large ID','classify(Map.of("k",5000L),"k",5000L)','200']],
  'One map lookup classifies the request. The live service also needs an atomic claim so two new requests cannot both win.');
add('dsa','lab-lower-bound','Find a pickup window','Medium','dsa/binary-search',['Binary search','Arrays'],
  'Return the first index at which a sorted slot is at least the target. Return the array length if the target is later than every slot.',
  'Non-null sorted int array, length 0 through 1000000. Duplicates are allowed. Use O(log n) time.',
  ['Use a half-open interval.','When the middle value qualifies, keep searching to its left.'],
  'static int pickup(int[] slots, int target)',
  'static int pickup(int[] slots, int target) { int lo=0, hi=slots.length; while(lo<hi){int mid=lo+(hi-lo)/2; if(slots[mid]<target) lo=mid+1; else hi=mid;} return lo; }',
  [['Repeated','pickup(new int[]{5,10,10,30},10)','1','Index one is the first matching minute.'],['Too late','pickup(new int[]{1,2},5)','2','Both entries are earlier.'],['No slots','pickup(new int[]{},3)','0'],['Early','pickup(new int[]{3,7},1)','0'],['Between','pickup(new int[]{1,8},6)','1']],
  'Every index before lo is too early. Every index at or after hi qualifies. Halving the unknown interval gives logarithmic time and constant space.');
add('dsa','lab-popular','Break a popularity tie','Medium','dsa/hash-frequency',['Hash map','Counting'],
  'Return the most frequently reserved book. Break a tie using the smallest ID. For empty input return -1.',
  'Up to 100000 positive book IDs. The input array is non-null. Aim for expected linear time.',
  ['Count occurrences in a map.','Compare the ID as well as the frequency.'],
  'static int popular(int[] books)',
  'static int popular(int[] books) { Map<Integer,Integer> counts = new HashMap<>(); int best=-1, high=0; for(int id:books) { int n=counts.merge(id,1,Integer::sum); if(n>high || (n==high && id<best)){high=n;best=id;} } return best; }',
  [['Tie','popular(new int[]{7,3,3,7})','3','Both occur twice and 3 is smaller.'],['Leader','popular(new int[]{1,4,4})','4','Book 4 has two reservations.'],['Empty','popular(new int[]{})','-1'],['New tie','popular(new int[]{20,10,20,10})','10'],['Single','popular(new int[]{8})','8']],
  'Maintain the best count seen after each increment. The map uses O(k) space for k distinct books.');
add('dsa','lab-window','Find a waitlist with distinct readers','Medium','dsa/waitlist',['Sliding window','Hash map'],
  'Return the maximum length of a contiguous sequence of distinct reader IDs in arrival order.',
  'The non-null input contains up to 100000 positive IDs. No sorting or reordering.',
  ['Store the last index of each reader.','The left edge can only move forward.'],
  'static int distinct(int[] ids)',
  'static int distinct(int[] ids) { Map<Integer,Integer> last=new HashMap<>(); int left=0,best=0; for(int i=0;i<ids.length;i++){ Integer prev=last.put(ids[i],i); if(prev!=null) left=Math.max(left,prev+1); best=Math.max(best,i-left+1); } return best; }',
  [['Middle repeat','distinct(new int[]{1,2,1,3})','3','The final three are 2,1,3.'],['Same reader','distinct(new int[]{4,4,4})','1','Two adjacent IDs would repeat.'],['Empty','distinct(new int[]{})','0'],['Old duplicate','distinct(new int[]{1,2,2,1})','2'],['Unique','distinct(new int[]{3,4,5})','3']],
  'Advance the start past an earlier occurrence only if it is inside the current window. Each reader is processed once with expected constant-time map operations.');

function sql(id,title,level,lesson,topic,task,schema,starter,answer,hints,cases,explanation) {
  add('sql','lab-'+id,title,level,'databases/'+lesson,[topic,'PostgreSQL'],task,
    'Use a single SELECT. All ID and quantity values are positive integers. Return the numeric columns in the requested order.',
    hints,schema+'\n-- start\n'+starter,answer,cases,explanation);
}
const bookings='CREATE TABLE reservations(id int PRIMARY KEY, reader_id int, book_id int);';
const insert='INSERT INTO reservations VALUES ';
sql('readers','Count different readers per book','Easy','grouping-and-having','Aggregation',
  'Return book_id and the count of distinct readers, sorted by book_id ascending.',bookings,'SELECT book_id FROM reservations;',
  'SELECT book_id, COUNT(DISTINCT reader_id) FROM reservations GROUP BY book_id ORDER BY book_id;',
  ['Group by book, not by reader.','Repeated reservations by the same reader count once per book.'],
  [['Repeat',insert+'(1,3,10),(2,3,10),(3,9,10);',[[10,2]],'Two readers made three bookings.'],['Two titles',insert+'(2,3,20),(1,3,10);',[[10,1],[20,1]],'Count the same reader on each title.'],['Empty','',[]],['Single',insert+'(8,1,3);',[[3,1]]]],
  'Aggregate at book granularity. DISTINCT applies to the reader column within each group.');
sql('duplicates','Find repeat bookings','Medium','grouping-and-having','HAVING',
  'Report reader_id, book_id and count for pairs with two or more reservations. Sort by reader_id then book_id ascending.',bookings,'SELECT reader_id,book_id FROM reservations;',
  'SELECT reader_id,book_id,COUNT(*) FROM reservations GROUP BY reader_id,book_id HAVING COUNT(*)>=2 ORDER BY reader_id,book_id;',
  ['A pair identifies a group.','Filter after the aggregate is known.'],
  [['One pair',insert+'(1,3,10),(2,3,10),(3,3,20);',[[3,10,2]],'Only book 10 repeats.'],['Different readers',insert+'(1,2,10),(2,3,10);',[],'Sharing a book does not duplicate a pair.'],['Empty','',[]],['Ordering',insert+'(1,8,10),(2,8,10),(3,7,20),(4,7,20),(5,7,20);',[[7,20,3],[8,10,2]]]],
  'HAVING filters complete groups. A repeated pair is a signal for investigation, not proof of a retry.');
sql('next-page','Fetch the next history page','Medium','pagination','Keyset pagination',
  'Return the next two reservation IDs for reader 3 after cursor ID 50, newest ID first. Only smaller IDs are eligible.',bookings,'SELECT id FROM reservations;',
  'SELECT id FROM reservations WHERE reader_id=3 AND id<50 ORDER BY id DESC LIMIT 2;',
  ['Exclude the cursor itself.','Apply the reader filter before the limit.'],
  [['Boundary',insert+'(50,3,10),(49,3,20),(42,3,20),(41,3,20);',[[49],[42]],'Skip the cursor and take two.'],['Other reader',insert+'(45,2,10),(22,3,10);',[[22]],'The reader can see only their own rows.'],['Empty','',[]],['New rows',insert+'(51,3,10),(60,3,20);',[]]],
  'Apply a strict cursor and a stable order. A composite index on reader_id and id can help on large histories.');
sql('balance','Compute a running stock balance','Hard','advanced-sql-window-functions-cte','Window functions',
  'Return book_id, event_id and cumulative quantity per book in event_id order. Sort the output by book_id and event_id. Each row adds stock.',
  'CREATE TABLE deliveries(event_id int PRIMARY KEY, book_id int, quantity int);','SELECT book_id,event_id FROM deliveries;',
  'SELECT book_id,event_id,SUM(quantity) OVER (PARTITION BY book_id ORDER BY event_id ROWS UNBOUNDED PRECEDING) FROM deliveries ORDER BY book_id,event_id;',
  ['Keep every row with a window aggregate.','Reset the running sum for each book.'],
  [['Two events','INSERT INTO deliveries VALUES (2,10,4),(1,10,2);',[[10,1,2],[10,2,6]],'Event 1 adds two before event 2 adds four.'],['Different books','INSERT INTO deliveries VALUES (1,20,3),(2,10,2);',[[10,2,2],[20,1,3]],'Each book starts at zero.'],['Empty','',[]],['Interleaved','INSERT INTO deliveries VALUES (1,10,1),(2,30,2),(3,10,5);',[[10,1,1],[10,3,6],[30,2,2]]]],
  'PARTITION BY separates balances. The window order accumulates events and the final ORDER BY controls presentation.');
module.exports = exercises;

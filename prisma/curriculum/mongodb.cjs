'use strict';

module.exports = {
  slug: 'mongodb',
  title: 'MongoDB',
  description: 'Build a library catalog in mongosh. Query nested documents, aggregate branch totals and reserve a copy with one atomic update.',
  tags: ['MongoDB', 'Documents', 'CRUD', 'Aggregation', 'Compound indexes'],
  level: 'Beginner',
  position: 22,
  language: 'javascript',
  lessons: [
    {
      slug: 'book-documents',
      title: 'Store a book and its shelves in one document',
      description: 'Create a collection and decide which data belongs inside a book.',
      concept: 'Start with the book detail page',
      intro: `When a reader opens a title, the page needs the branch counts too. MongoDB stores records as **BSON documents**. A document can hold an array of smaller documents. Embed one shelf per branch when that list is short and usually read with the book. Store a growing history of loans separately with a book ID.

Connect mongosh to a disposable MongoDB 8.0 instance. Run each block in order in the same shell. The first line selects a practice database. Use a fresh, empty database name if this one is already in use. Never run the lab against application data.`,
      task: 'Insert the three books into the books collection. Predict how many documents you will count even though the books occupy four shelves.',
      code: `db = db.getSiblingDB("backendstack_library_lab")
db.books.insertMany([
  { _id: 7, title: "Atlas", kind: "reference", shelves: [
    { branch: "East", available: 1 },
    { branch: "West", available: 0 }
  ] },
  { _id: 9, title: "Tides", kind: "fiction", shelves: [
    { branch: "East", available: 3 }
  ] },
  { _id: 12, title: "Birds", kind: "reference", shelves: [
    { branch: "West", available: 2 }
  ] }
])
db.books.countDocuments({})`,
      review: `The count is 3. Each document has a unique **_id** in this collection. A second insert with the same IDs raises a duplicate key error. If you reconnect, select the same database with the first line and check the count before continuing.

Try db.books.findOne({ _id: 7 }) to see both shelves in one read. A string "7" and the number 7 are different keys. Use the numeric ID throughout this lab.`,
      reference: 'data-modeling/concepts/embedding-vs-references',
    },
    {
      slug: 'filter-and-project',
      title: 'Return just the fields a search result needs',
      description: 'Filter, project and sort a cursor before limiting a search page.',
      concept: 'Which reference book comes first?',
      intro: `Start with [the three books](/courses/mongodb/book-documents). A search card needs a title and a link. The first argument to find selects matching documents. The second is a **projection** that controls which fields come back. MongoDB includes _id by default even when the projection only names title.

A cursor describes the results. Sort by title and then by the unique ID to give equal titles a predictable order. Use toArray only for a small, bounded result like this page.`,
      task: 'Predict the first card. Change the limit to 2 and compare the returned fields with the original documents.',
      code: `db.books.find(
  { kind: "reference" },
  { title: 1 }
).sort({ title: 1, _id: 1 }).limit(1).toArray()`,
      review: `The first card contains _id 7 and title Atlas. Raising the limit adds Birds with ID 12. Tides belongs to fiction. The shelves are still stored, even though the projection leaves them out.

Try { title: 1, _id: 0 } for a list of names. It saves a field, but a client that builds a detail link from the ID will have to change. Keep ID in the search response.`,
      reference: 'tutorial/project-fields-from-query-results',
    },
    {
      slug: 'edit-a-book',
      title: 'Correct a title without replacing the book',
      description: 'Use insertOne, updateOne and deleteOne on a temporary catalog entry.',
      concept: 'A typo appears in a draft',
      intro: `A librarian has entered Maps as “Mpas”. Use **$set** to change one field. A replacement document containing only a title would also remove the kind and shelves. Include the old title in the filter so a stale correction cannot silently overwrite a newer edit.

Work on a disposable draft with ID 99 in the lab collection. Run the statements individually so you can read each result.`,
      task: 'Predict matchedCount and modifiedCount for both attempts. Inspect the document before removing the draft.',
      code: `db.books.insertOne({
  _id: 99, title: "Mpas", kind: "draft", shelves: []
})
db.books.updateOne(
  { _id: 99, title: "Mpas" }, { $set: { title: "Maps" } }
)
db.books.updateOne(
  { _id: 99, title: "Mpas" }, { $set: { title: "Maps" } }
)
db.books.findOne({ _id: 99 })
db.books.deleteOne({ _id: 99, kind: "draft" })
db.books.countDocuments({})`,
      review: `The first correction matches and modifies one document. The next matches zero because the typo is gone. The draft still has its kind and empty shelves. Deletion removes one draft and leaves three books.

To see a third outcome, repeat the update before deletion with only _id in the filter. Setting Maps to Maps matches one document and modifies zero. Check both counts before deciding whether an edit missed its target.`,
      reference: 'reference/method/db.collection.updateOne',
    },
    {
      slug: 'same-shelf',
      title: 'Find a copy at the requested branch',
      description: 'Reproduce a false match across two array elements and fix it with $elemMatch.',
      concept: 'West displays a book it cannot lend',
      intro: `Atlas has a West shelf and a positive count at East. Separate dotted predicates can each find their own matching element in the shelves array. A pickup search needs both conditions to hold on **one shelf**.

Run both searches on the original three books. The first uses independent paths. The second places the branch and count checks inside $elemMatch. Both queries return entire matching books with only the requested fields projected.`,
      task: 'List the expected IDs for West before running the queries. Which book should disappear from the second result?',
      code: `db.books.find({
  "shelves.branch": "West",
  "shelves.available": { $gt: 0 }
}, { title: 1 }).sort({ _id: 1 }).toArray()

db.books.find({
  shelves: { $elemMatch: {
    branch: "West", available: { $gt: 0 }
  } }
}, { title: 1 }).sort({ _id: 1 }).toArray()`,
      review: `The first result includes Atlas and Birds. The second contains only Birds, ID 12. Atlas passed the first query because West supplied the name and East supplied the stock.

Change West to East and repeat. Both searches now return Atlas and Tides. A test using only East would have missed the bug. Keep the case where two shelves satisfy different parts of the filter.`,
      reference: 'reference/operator/query/elemMatch',
    },
    {
      slug: 'branch-pipeline',
      title: 'Aggregate available copies by branch',
      description: 'Turn embedded shelves into rows and calculate two different totals.',
      concept: 'Decide what each stage counts',
      intro: `The branch report needs the number of titles readers can borrow and the total number of copies. One book can contribute to several branches. An **aggregation pipeline** passes each stage's output to the next stage.

$unwind produces a record for each shelf. $match removes empty shelves. After that, each remaining record represents one available title at one branch because this sample has one shelf per book and branch.`,
      task: 'Predict the number of records after each stage. Try running just the first stage, then add the rest in order.',
      code: `db.books.aggregate([
  { $unwind: "$shelves" },
  { $match: { "shelves.available": { $gt: 0 } } },
  { $group: {
    _id: "$shelves.branch",
    titles: { $sum: 1 },
    copies: { $sum: "$shelves.available" }
  } },
  { $sort: { _id: 1 } }
]).toArray()`,
      review: `Three books expand to four shelves. The filter leaves three shelves. Grouping gives East two titles and four copies, followed by West with one title and two copies. The final sort fixes the display order.

Remove $match and run again. West now has two listed titles and still only two copies. Filtering positive counts before unwinding alone would also let the empty West shelf survive because Atlas has stock at East.`,
      reference: 'core/aggregation-pipeline',
    },
    {
      slug: 'catalog-index',
      title: 'Check a compound index against a search page',
      description: 'Read execution statistics and match the index order to a filter and sort.',
      concept: 'Measure the reference search',
      intro: `The search page filters by kind, orders by title and breaks ties with _id. A **compound index** orders keys by the fields you specify. With kind fixed to one value, the remaining keys follow the requested title and ID order.

Use explain with executionStats to see the winning plan and the work the query performed. The two searches below differ only in whether the new index is available.`,
      task: 'Run each command separately. Compare nReturned, totalDocsExamined and totalKeysExamined under executionStats. Look for a separate SORT stage.',
      code: `db.books.find({ kind: "reference" }, { title: 1 }).sort({
  title: 1, _id: 1
}).limit(1).explain("executionStats")

db.books.createIndex({ kind: 1, title: 1, _id: 1 })

db.books.find({ kind: "reference" }, { title: 1 }).sort({
  title: 1, _id: 1
}).limit(1).explain("executionStats")`,
      review: `Both searches return one result. A COLLSCAN reads collection documents. An IXSCAN reads index keys. If the index supplies every requested field, a covered plan can examine zero documents. The optimizer can still choose a collection scan for three books.

Remove the kind filter and inspect the plan again. Titles in this index are ordered within each kind, so scanning it in key order cannot give one global title order. Test with realistic data before paying the write cost of a second index.`,
      reference: 'core/indexes/index-types/index-compound',
    },
    {
      slug: 'claim-a-copy',
      title: 'Claim the last copy with a conditional update',
      description: 'Use a single atomic document update and verify which shelf changed.',
      concept: 'Two readers saw one copy',
      intro: `Maya and Ravi both saw Atlas at East. A prior search cannot guarantee availability at checkout. Repeat the positive stock condition in the write filter. **$elemMatch** identifies a qualifying shelf and the positional $ targets its first match. **$inc** subtracts one from that shelf.

MongoDB applies each single-document write atomically and checks that the filter still matches. This example assumes a single shelf per branch in the book and the original East count of one.`,
      task: 'Run the commands one at a time. Read modifiedCount for each request and inspect both shelves before restoring the practice copy.',
      code: `db.books.updateOne(
  { _id: 7, shelves: { $elemMatch: {
    branch: "East", available: { $gt: 0 }
  } } },
  { $inc: { "shelves.$.available": -1 } }
)
db.books.updateOne(
  { _id: 7, shelves: { $elemMatch: {
    branch: "East", available: { $gt: 0 }
  } } },
  { $inc: { "shelves.$.available": -1 } }
)
db.books.findOne({ _id: 7 })
db.books.updateOne(
  { _id: 7, shelves: { $elemMatch: { branch: "East", available: 0 } } },
  { $inc: { "shelves.$.available": 1 } }
)`,
      review: `Maya changes one document. Ravi matches zero. Before the final reset both shelves show zero. Run findOne again and verify East is back at one while West stays at zero.

This protects the count. A lost response with two copies available could still cause a second decrement on retry. If a receipt in another collection must commit with the claim, design a unique request key and use a transaction on a replica set or sharded cluster.

Compare [the PostgreSQL receipt](/courses/postgresql/reserve-and-record) or take the [MongoDB quiz](/quizzes).`,
      reference: 'core/write-operations-atomicity',
    },
  ],
  quiz: [
    ['Which data fits a short embedded array on the book detail page?', ['Every checkout ever made', 'All registered reader profiles', 'One shelf count per branch in a small library'], 2, 'A bounded list read with its parent fits this access pattern. Loan history can grow independently.'],
    ['What can matchedCount 1 and modifiedCount 0 mean after $set?', ['The document already held the requested value', 'The filter found nothing', 'The document was deleted'], 0, 'A match does not guarantee a change. Setting the same title can leave it unchanged.'],
    ['East has one copy and West has zero. Which filter requires stock at West?', ['A dotted branch condition alone', 'One $elemMatch with both conditions', 'Independent dotted branch and count conditions'], 1, 'Both tests must pass on the same shelf. Independent paths can match different elements.'],
    ['After unwinding one record per shelf, how do you total copies per branch?', ['Count the books before unwinding', 'Group by branch and sum $shelves.available', 'Sum 1 for each shelf'], 1, 'Each shelf may contain multiple copies. Summing 1 counts shelf records.'],
    ['Two callers want the last copy. What keeps the second update from subtracting again?', ['Sorting search results by title', 'Reading the book once before either update', 'Filtering on a positive count on the selected shelf in the update'], 2, 'After the first write, the same shelf no longer satisfies the second write filter.'],
  ],
};

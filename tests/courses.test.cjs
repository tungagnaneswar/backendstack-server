const test = require("node:test");
const assert = require("node:assert/strict");

test("public course reads only return published records", async () => {
  const key = require.resolve("../src/config/prisma.cjs");
  const records = [{ id: "first", is_published: true }, { id: "second", is_published: false }];
  const matches = where => item => Object.entries(where || {}).every(([k, v]) => item[k] === v);
  require.cache[key] = { exports: { courses: {
    findMany: ({ where }) => records.filter(matches(where)),
    findUnique: ({ where }) => records.find(matches(where)) ?? null,
  } } };
  const courses = require("../src/modules/course/course.service.cjs");
  assert.deepEqual(await courses.getCourses(), [records[0]]);
  assert.equal(await courses.getCourseById("first"), records[0]);
  assert.equal(await courses.getCourseById("second"), null);
});

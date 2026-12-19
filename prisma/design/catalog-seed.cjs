// One-time import of the original public catalogs. Runtime readers never import this file.
const assert = require('node:assert/strict');
const { randomUUID } = require('node:crypto');
const path = require('node:path');
const client = path.resolve(process.env.CLIENT_PROJECT_DIR || path.join(__dirname, '../../../backendstack-client'));
require(require.resolve('tsx/cjs', { paths: [client] }));
const data = name => require(path.join(client, 'src', name));

function publicationDate(value) {
  if (!value) return null;
  const day = /^\d{4}-\d{2}-\d{2}$/.test(value) ? value + 'T00:00:00Z' : value + ' UTC';
  return new Date(day).toISOString();
}

// Build rows in dependency order. One bulk insert per table keeps remote transactions short.
function buildCatalog() {
  const tables = new Map();
  function insert(table, fields) {
    if (!tables.has(table)) tables.set(table, []);
    tables.get(table).push(fields);
    return fields;
  }

  const { curriculum } = data('data/content/courses/curriculum.ts');
  const { getAllCourses, getCourseSlugForCourse } = data('data/content/courses/index.ts');
  const lessons = getAllCourses();
  let totalLessons = 0;
  for (const [index, course] of curriculum.entries()) {
    const { id } = insert('courses', {
      id: randomUUID(), is_published: true, title: course.title, description: course.description, level: course.level.split(' ')[0].toLowerCase(),
    });
    insert('course_catalog', {
      course_id: id, slug: course.slug, position: index + 1, icon: course.icon,
      tags: course.topics, level_label: course.level,
    });
    const chapters = lessons.filter(lesson => getCourseSlugForCourse(lesson) === course.slug);
    for (const [i, lesson] of chapters.entries()) {
      const { slug, title, description, category, author, readTime, keywords } = lesson;
      const row = insert('lessons', {
        id: randomUUID(), is_published: true, published_at: publicationDate(lesson.date),
        course_id: id, position: i + 1, slug, title, description, category, author, read_time: readTime, keywords,
      });
      totalLessons++;
      for (const [j, section] of lesson.sections.entries()) {
        insert('lesson_sections', {
          lesson_id: row.id, position: j + 1, anchor: section.id, title: section.title, content: section.content,
        });
      }
    }
  }
  assert.equal(totalLessons, lessons.length);

  const { tracks } = data('features/practice/tracks.ts');
  const { companies, problems } = data('features/practice/problems.ts');
  const { exerciseFor } = data('features/practice/exercises/index.ts');
  let totalProblems = 0;
  for (const [i, track] of tracks.entries()) {
    insert('practice_tracks', { ...track, position: i + 1 });
    const group = problems.filter(p => p.track === track.slug);
    for (const [j, problem] of group.entries()) {
      const { id, company, topics, title, difficulty, task, description, constraints, hints, solution } = problem;
      insert('practice_problems', {
        id, is_published: true, track_slug: track.slug, position: j + 1, company, company_url: companies[company],
        resource_url: problem.resource, topics,
      });
      totalProblems++;
      const exercise = exerciseFor(problem);
      const version = { problem_id: id, revision: 1 };
      insert('problem_versions', {
        ...version, title, difficulty, task, description, examples: problem.examples,
        constraints, hints, solution, kind: exercise.kind, starter: exercise.starter,
        reference_code: exercise.reference ?? null, review_criteria: exercise.criteria ?? [],
      });
      const cases = exercise.tests ?? exercise.cases ?? [];
      if (exercise.kind !== 'review') assert.ok(cases.length >= 2);
      for (const [k, test] of cases.entries()) {
        insert('practice_cases', {
          ...version, position: k + 1, name: test.name, input: test.expression ?? test.setup,
          expected: test.expected,
        });
      }
    }
  }
  assert.equal(totalProblems, problems.length);

  const { articles } = data('data/content/articles/index.ts');
  for (const [i, article] of articles.entries()) {
    const { slug, title, excerpt, author, readTime, coverImage, coverTheme, tags, sections, publishedAt, ...extra } = article;
    insert('articles', {
      position: i + 1, slug, title, excerpt, author, read_time: readTime,
      cover_image: coverImage ?? null, cover_theme: coverTheme, tags, sections,
      published_at: publicationDate(publishedAt), metadata: extra,
    });
  }
  const { curatedJobs } = data('features/jobs/data/jobsData.ts');
  for (const job of curatedJobs) {
    const { id, title, company, location, type, experience, salary, batch, source, tags, description, requirements } = job;
    insert('jobs', {
      is_published: true, company_logo: job.companyLogo ?? null,
      posted_at: publicationDate(job.postedAt), deadline: publicationDate(job.deadline),
      id, title, company, location, type, experience, salary: salary ?? null, batch: batch ?? null, source,
      source_url: job.sourceUrl, company_color: job.companyColor ?? null, tags, description, requirements,
      verified: job.verified ?? false, featured: job.featured ?? false,
    });
  }
  const { developerResources } = data('features/resources/data/resourcesData.ts');
  for (const [i, { id, title, category, url, description, pricing, tags }] of developerResources.entries()) {
    insert('resources', { position: i + 1, is_published: true, id, title, category, url, description, pricing, tags });
  }

  const { questions } = data('features/interview-prep/data/questions.ts');
  for (const [category, items] of Object.entries(questions)) {
    for (const [i, item] of items.entries()) {
      insert('interview_questions', {
        category, position: i + 1, question: item.q, answer: item.a, example: item.example, is_published: true,
      });
    }
  }
  return tables;
}

async function loadCatalog(tx, tables = buildCatalog()) {
  for (const [table, rows] of tables) {
    // Identifiers come only from the mappings above. Values travel as one JSON parameter.
    const columns = Object.keys(rows[0]).map(name => '"' + name + '"').join(', ');
    const sql = `INSERT INTO public."${table}" (${columns})
      SELECT ${columns} FROM jsonb_populate_recordset(NULL::public."${table}", $1::jsonb)`;
    const result = await tx.query(sql, [JSON.stringify(rows)]);
    assert.equal(result.rowCount ?? result.affectedRows, rows.length, table);
  }

  // Insert cases while revisions are still editable, then freeze just this import.
  const ids = tables.get('practice_problems').map(row => row.id);
  await tx.query('UPDATE public.problem_versions SET published_at = now() WHERE problem_id = ANY($1) AND revision = 1 AND published_at IS NULL', [ids]);
  return tables.get('lessons')[0].id;
}

module.exports = { buildCatalog, loadCatalog };

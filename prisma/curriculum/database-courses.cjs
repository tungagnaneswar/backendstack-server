'use strict';
const { randomUUID } = require('node:crypto');
const courses = [require('./postgresql.cjs'), require('./mongodb.cjs')];
const marker = 'backendstack-10-database-courses';

function sectionsFor(course, lesson) {
  const reference = course.slug === 'postgresql'
    ? 'https://www.postgresql.org/docs/17/' + lesson.reference + '.html'
    : 'https://www.mongodb.com/docs/manual/' + lesson.reference + '/';
  const example = [lesson.task, '', '```' + course.language, lesson.code, '```'].join('\n');
  return [
    { anchor: 'concept', title: lesson.concept, content: lesson.intro },
    { anchor: 'experiment', title: 'Predict and run', content: example },
    { anchor: 'review', title: 'Check your result', content: lesson.review +
      '\n\n[' + course.title + ' documentation](' + reference + ')' },
  ];
}

// Called inside the curriculum transaction after release 06.
async function installDatabaseCourses(db, insert) {
  await db.query('SELECT pg_advisory_xact_lock(hashtext($1))', [marker]);
  const prior = await db.query('SELECT 1 FROM public._migrations WHERE filename=$1', [marker]);
  if (prior.rows.length) return { alreadyInstalled: true };

  const published_at = new Date().toISOString();
  let newLessons = 0;
  for (const course of courses) {
    const { slug, title, description, level, position, tags } = course;
    const course_id = randomUUID();
    await insert(db, 'courses', [{
      id: course_id, title, description, level: level.toLowerCase(), is_published: true,
    }]);
    await insert(db, 'course_catalog', [{ course_id, slug, position, level_label: level, tags }]);

    const sections = [];
    const lessons = course.lessons.map((lesson, i) => {
      const id = randomUUID();
      const blocks = sectionsFor(course, lesson);
      blocks.forEach((block, j) => sections.push({ lesson_id: id, position: j + 1, ...block }));
      const words = blocks.map(block => block.content).join(' ').split(/\s+/).length;
      return {
        id, course_id, position: i + 1, slug: lesson.slug, title: lesson.title,
        description: lesson.description, category: title, keywords: [lesson.title, ...tags],
        author: 'BackendStack', read_time: Math.max(2, Math.ceil(words / 115)) + ' min read',
        is_published: true, published_at,
      };
    });
    await insert(db, 'lessons', lessons);
    await insert(db, 'lesson_sections', sections);
    newLessons += lessons.length;

    const quiz_id = randomUUID();
    await insert(db, 'quizzes', [{ id: quiz_id, course_id, title: title + ' library lab', is_published: true }]);
    await insert(db, 'quiz_questions', course.quiz.map(([prompt, options, correct_index, explanation], i) =>
      ({ quiz_id, position: i + 1, prompt, options, correct_index, explanation })));
  }
  await db.query('INSERT INTO public._migrations(filename) VALUES ($1)', [marker]);
  return { modules: courses.length, newLessons, quizzes: courses.length };
}

module.exports = { courses, installDatabaseCourses };

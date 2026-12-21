'use strict';

const { randomUUID } = require('node:crypto');
const { requireValue } = require('./learning.cjs');
const { fieldsFor, readFields } = require('./content-fields.cjs');
const { collections, requirePermission } = require('../../middlewares/admin.middleware.cjs');
const { scopedTransaction } = require('../../config/session.cjs');

// SQL identifiers are fixed here. The router registers one path per collection.
const tables = { problems:'practice_problems', interviews:'interview_questions' };
const titles = {
  problems:'(SELECT title FROM problem_versions WHERE problem_id=t.id ORDER BY revision DESC LIMIT 1)',
  interviews:'t.question',
};
const subtitles = {
  courses:'t.level',lessons:'t.category',problems:'t.track_slug',articles:'t.slug',jobs:'t.company',
  resources:"concat_ws(' · ',t.category,t.pricing)",interviews:'t.category',
  quizzes:"(SELECT count(*) FROM quiz_questions WHERE quiz_id=t.id) || ' questions'",
};
const version = 'updated_at::text AS version';
const stale = 'This item changed. Refresh the library and try again.';
const published = name => name === 'articles' ? 'coalesce(published_at <= now(),false)' : 'is_published';
const unpublish = name => name === 'articles' ? 'published_at=NULL' : 'is_published=false';
const keyFor = name => name === 'articles' ? 'slug' : 'id';
const tableFor = name => tables[name] || name;

function articleInput(section) {
  const { type } = section;
  const heading = section.heading ?? section.title ?? section.author ?? section.alt ?? '';
  const content = section.body ?? section.items ?? section.quote ?? section.url;
  return { type, heading, text:Array.isArray(content) ? content.join('\n') : content };
}

function articleOutput(section, previous) {
  const { type, heading, text } = section;
  const old = previous?.type === type ? previous : {};
  const lines = text.split('\n').map(line => line.trim()).filter(Boolean);
  if (type === 'paragraphs') return { type,heading:heading || undefined,body:lines };
  if (type === 'quote') return { ...old,type,author:heading || undefined,quote:text };
  requireValue(heading, 'Add a heading or image alt text to each section.');
  if (type === 'callout') return { type,title:heading,tone:old.tone || 'note',body:text };
  if (type === 'image') {
    requireValue(/^\/(?![\\/])/.test(text) || /^https:\/\/(images\.unsplash\.com|diplo-media\.s3\.eu-central-1\.amazonaws\.com|storage\.googleapis\.com|images\.pexels\.com|encrypted-tbn0\.gstatic\.com)\//.test(text),
      'Use a local image or an approved image host.');
    return { ...old,type,url:text,alt:heading };
  }
  return { type,heading,items:lines };
}

async function details(name, id, rows) {
  const [item] = await rows(`SELECT *,${version},${published(name)} AS published
    FROM ${tableFor(name)} WHERE ${keyFor(name)}=$1 AND deleted_at IS NULL`,[id]);
  requireValue(item,'This item is unavailable.',404);
  switch (name) {
    case 'courses': {
      const [info] = await rows('SELECT slug,position,level_label,icon,tags FROM course_catalog WHERE course_id=$1',[id]);
      Object.assign(item,info);
      item.price = Number(item.price);
      if (item.duration_hours != null) item.duration_hours = Number(item.duration_hours);
      break;
    }
    case 'lessons':
      item.sections = await rows('SELECT title,content FROM lesson_sections WHERE lesson_id=$1 ORDER BY position',[id]);
      break;
    case 'quizzes':
      item.questions = await rows('SELECT prompt,options,correct_index+1 AS answer,explanation FROM quiz_questions WHERE quiz_id=$1 ORDER BY position',[id]);
      break;
    case 'jobs':
      for (const key of ['deadline','posted_at']) item[key] = item[key]?.toISOString().slice(0,10);
      break;
    case 'articles':
      item.author_name = item.author.name;
      item.author_role = item.author.role;
      item.summary = item.metadata.summary;
      item.sections = item.sections.map(articleInput);
      break;
    case 'problems': {
      const [latest] = await rows(`SELECT revision,title,difficulty,kind,task,description,examples,"constraints",
        hints,starter,solution,reference_code,review_criteria FROM problem_versions
        WHERE problem_id=$1 ORDER BY revision DESC LIMIT 1`,[id]);
      Object.assign(item,latest);
      item.cases = await rows(`SELECT name,input,expected FROM practice_cases
        WHERE problem_id=$1 AND revision=$2 ORDER BY position`,[id,latest?.revision]);
      if (item.kind === 'sql') item.cases.forEach(test => { test.expected = JSON.stringify(test.expected); });
      break;
    }
  }
  return item;
}

async function children(name, id, data, rows) {
  if (name === 'courses') {
    await rows(`INSERT INTO course_catalog(course_id,slug,position,level_label,icon,tags)
      VALUES ($1,$2,$3,$4,$5,$6) ON CONFLICT(course_id) DO UPDATE SET
        slug=$2,position=$3,level_label=$4,icon=$5,tags=$6,updated_at=now()`,
      [id,data.slug,data.position,data.level_label,data.icon,data.tags]);
  }
  if (name === 'lessons' || name === 'quizzes') {
    const lesson = name === 'lessons';
    const blocks = lesson ? data.sections : data.questions;
    const [prior] = await rows(lesson
      ? 'SELECT count(*) AS n FROM lesson_sections WHERE lesson_id=$1'
      : 'SELECT count(*) AS n FROM quiz_questions WHERE quiz_id=$1',[id]);
    requireValue(blocks.length >= Number(prior.n),'Existing sections and questions must be retained.');
    for (const [index, block] of blocks.entries()) {
      if (lesson) {
        await rows(`INSERT INTO lesson_sections(lesson_id,position,anchor,title,content)
          VALUES ($1,$2,$3,$4,$5) ON CONFLICT (lesson_id,position) DO UPDATE SET title=$4,content=$5`,
          [id,index+1,randomUUID(),block.title,block.content]);
      } else {
        requireValue(block.options.length >= 2 && block.answer <= block.options.length,
          'Check the answer number and enter at least two options for each question.');
        await rows(`INSERT INTO quiz_questions(quiz_id,position,prompt,options,correct_index,explanation)
          VALUES ($1,$2,$3,$4,$5,$6) ON CONFLICT (quiz_id,position) DO UPDATE SET
          prompt=$3,options=$4,correct_index=$5,explanation=$6`,
          [id,index+1,block.prompt,block.options,block.answer-1,block.explanation]);
      }
    }
  }
  if (name === 'problems') {
    const review = data.kind === 'review';
    requireValue(data.hints.length === 2,'Enter exactly two hints.');
    requireValue(review ? data.review_criteria.length && !data.cases.length : data.cases.length >= 2 && !data.review_criteria.length,
      'Use criteria for review exercises, or at least two test cases for Java and SQL.');
    requireValue(data.kind !== 'java' || data.reference_code,'Add a Java reference solution.');
    const [{ revision }] = await rows(`INSERT INTO problem_versions(problem_id,revision,title,difficulty,kind,task,
      description,examples,"constraints",hints,starter,solution,reference_code,review_criteria)
      VALUES ($1,(SELECT coalesce(max(revision),0)+1 FROM problem_versions WHERE problem_id=$1),
        $2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13) RETURNING revision`,
      [id,data.title,data.difficulty,data.kind,data.task,data.description,JSON.stringify(data.examples),
        data.constraints,data.hints,data.starter,data.solution,data.reference_code,data.review_criteria]);
    for (const [index,test] of data.cases.entries()) {
      let expected = test.expected;
      if (data.kind === 'sql') {
        try { expected = JSON.parse(expected); } catch { expected = null; }
        requireValue(Array.isArray(expected) && expected.every(row => Array.isArray(row) && row.every(Number.isFinite)),
          'Use numeric rows for SQL results, for example [[1,2],[3,4]].');
      }
      await rows('INSERT INTO practice_cases(problem_id,revision,position,name,input,expected) VALUES ($1,$2,$3,$4,$5,$6)',
        [id,revision,index+1,test.name,test.input,JSON.stringify(expected)]);
    }
    if (data.published) await rows('UPDATE problem_versions SET published_at=now() WHERE problem_id=$1 AND revision=$2',[id,revision]);
  }
}

function columns(name, data, old) {
  const values = { ...data };
  delete values.published;
  if (name === 'articles') {
    requireValue(!old || data.sections.length >= old.sections.length, 'Keep existing sections when editing an article.');
    requireValue(!old || old.slug === data.slug, 'Published article URLs are stable. Keep the existing slug.');
    delete values.slug;
    delete values.author_name;
    delete values.author_role;
    delete values.summary;
    values.author = { ...old?.author, name:data.author_name, role:data.author_role };
    values.metadata = { highlights:[], bestFor:[], watchFor:[], quickPrompts:[], modelTiers:[],
      pricingOverview:'', updateCadence:'', ...old?.metadata, summary:data.summary || data.excerpt };
    values.sections = JSON.stringify(data.sections.map((section,i) => articleOutput(section,old?.sections[i])));
    values.cover_theme = old?.cover_theme ?? 'from-teal-500/10 to-sky-500/10';
    values.published_at = data.published ? (old?.published_at && old.published_at <= new Date() ? old.published_at : new Date()) : null;
  } else {
    values.is_published = data.published;
  }
  if (name === 'lessons') {
    delete values.sections;
    if (data.published) values.published_at = old?.published_at || new Date();
  }
  if (name === 'quizzes') delete values.questions;
  if (name === 'courses') {
    for (const key of ['slug','position','level_label','icon','tags']) delete values[key];
  }
  if (name === 'problems') {
    const { track_slug,position,company,company_url,resource_url,topics } = data;
    return { track_slug,position,company,company_url,resource_url,topics,is_published:data.published };
  }
  if (name === 'jobs') {
    requireValue(!data.deadline || !data.posted_at || data.deadline >= data.posted_at,'Deadline precedes the posting date.');
    for (const key of ['posted_at','deadline']) {
      if (old?.[key]?.toISOString().slice(0,10) === data[key]) values[key] = old[key];
    }
  }
  return values;
}

async function save(name, key, body, rows) {
  const table = tableFor(name);
  const primary = keyFor(name);
  const fields = await fieldsFor(name,rows);
  const data = readFields(fields,body);
  requireValue(typeof body.published === 'boolean','Choose a publication status.');
  data.published = body.published;
  const id = key ?? (name === 'articles' ? data.slug : randomUUID());
  let old;
  if (key) {
    [old] = await rows(`SELECT * FROM ${table} WHERE ${primary}=$1 AND updated_at::text=$2 AND deleted_at IS NULL FOR UPDATE`,
      [id,body.version]);
    requireValue(old,stale,409);
  }
  // Only column names from the fixed field definitions can enter the statement.
  const values = columns(name,data,old);
  const keys = Object.keys(values);
  const args = [id,...Object.values(values)];
  if (key) {
    const assignments = keys.map((k,i) => '"'+k+'"=$'+(i+2)).join(',');
    await rows(`UPDATE ${table} SET ${assignments},updated_at=clock_timestamp() WHERE ${primary}=$1`,args);
  } else {
    await rows(`INSERT INTO ${table} (${primary},${keys.map(k=>'"'+k+'"').join(',')})
      VALUES (${args.map((_,i)=>'$'+(i+1)).join(',')})`,args);
  }
  await children(name,id,data,rows);
  return details(name,id,rows);
}

function contentRoutes(router, pool, handle) {
  const editor = action => handle(async req => {
    try {
      return await scopedTransaction(pool, client => action(req,async (sql,args=[]) => (await client.query(sql,args)).rows));
    } catch (err) {
      if (err.code === '23505') requireValue(false,'That URL or position is already reserved. Check Trash or choose another.',409);
      if (err.code === '42501') requireValue(false,'Content access required.',403);
      if (['23514','23503','22P02','22003','22007'].includes(err.code)) requireValue(false,'Check the form values and related content.');
      throw err;
    }
  });
  const allowed = (user,name) => user.role === 'superadmin' || (user.role === 'admin' &&
    (user.permissions.includes('content') || user.permissions.includes(name)));
  router.get('/admin/content',editor(async (req,rows) => {
    const names = collections.filter(name => allowed(req.user,name));
    requireValue(names.length,'Content access required.',403);
    return rows(names.map(name => `SELECT '${name[0].toUpperCase()+name.slice(1)}' AS "Collection",
      count(*) AS "Total",count(*) FILTER (WHERE ${published(name)}) AS "Published"
      FROM ${tableFor(name)} WHERE deleted_at IS NULL`).join(' UNION ALL '));
  }));

  for (const name of collections) {
    const table = tableFor(name);
    const key = keyFor(name);
    const path = '/admin/content/' + name;
    const permit = requirePermission(name);
    const archive = restore => editor(async (req,rows) => {
      const [item] = await rows(`UPDATE ${table} SET deleted_at=${restore ? 'NULL' : 'now()'},
        ${unpublish(name)}, updated_at=clock_timestamp() WHERE ${key}=$1 AND updated_at::text=$2
        AND deleted_at IS ${restore ? 'NOT ' : ''}NULL RETURNING ${key} AS id,${version}`,
        [req.params.id,req.body?.version]);
      requireValue(item,stale,409);
      return item;
    });
    const create = editor((req,rows) => save(name,null,req.body,rows));
    const update = editor((req,rows) => save(name,req.params.id,req.body,rows));
    router.get(path,permit,editor(async (req,rows) => {
      const fields = await fieldsFor(name,rows);
      const title = titles[name] || 't.title';
      const extra = name === 'resources' ? ',t.tags,t.url' : '';
      const order = name === 'resources' ? 't.position,t.id' : 't.updated_at DESC,t.'+key;
      const items = await rows(`SELECT t.${key} AS id,${title} AS title,${subtitles[name]} AS subtitle,
        ${published(name)} AS published,deleted_at AS "deletedAt",${version}${extra}
        FROM ${table} t ORDER BY ${order}`);
      if (fields.some(f => f.key === 'position')) {
        const [{ next }] = await rows('SELECT coalesce(max(position),0)+1 AS next FROM ' +
          (name === 'courses' ? 'course_catalog' : table));
        return { fields,items,next };
      }
      return { fields,items };
    }));
    router.get(path+'/:id',permit,editor((req,rows) => details(name,req.params.id,rows)));
    router.post(path,permit,create);
    router.put(path+'/:id',permit,update);
    router.delete(path+'/:id',permit,archive(false));
    router.post(path+'/:id/restore',permit,archive(true));

    // Older clients can still manage resources. DELETE now always moves to Trash.
    if (name === 'resources') {
      router.get('/admin/resources',permit,editor(async (req,rows) => {
        const fields = await fieldsFor(name,rows);
        const items = await rows(`SELECT *,${version},is_published AS published FROM resources
          WHERE deleted_at IS NULL ORDER BY position,id`);
        return {items,categories:fields.find(f=>f.key==='category').choices,pricingOptions:fields.find(f=>f.key==='pricing').choices};
      }));
      router.post('/admin/resources',permit,create);
      router.put('/admin/resources/:id',permit,update);
      router.delete('/admin/resources/:id',permit,archive(false));
    }
  }
}

module.exports = { contentRoutes };

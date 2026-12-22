'use strict';
const { randomUUID } = require('node:crypto');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const assert = require('node:assert/strict');
const { build } = require('./catalog.cjs');
const articles = require('./incidents.cjs');
const { installDatabaseCourses } = require('./database-courses.cjs');
const marker = 'backendstack-06-reservation-curriculum';

// Identifiers only come from the hardcoded table names and first-party row
// constructors below. All content travels in a single bound JSON parameter.
async function insert(db,table,rows) {
  if (!rows.length) return;
  const fields = Object.keys(rows[0]);
  if (![table,...fields].every(key => /^[a-z_]+$/.test(key))) throw new Error('Unexpected column');
  const columns = fields.map(key=>'"'+key+'"').join(',');
  const result = await db.query('INSERT INTO public.'+table+' ('+columns+') SELECT '+columns+
    ' FROM jsonb_populate_recordset(NULL::public.'+table+',$1::jsonb)', [JSON.stringify(rows)]);
  assert.equal(result.rowCount ?? result.affectedRows,rows.length,table);
}

async function installReservation(db) {
  const { tracks, javaOrder, lessons, extensions, quizzes, questions, exercises } = build();
  await db.query("SET LOCAL lock_timeout='5s'");
  await db.query("SET LOCAL statement_timeout='30s'");
  await db.query('SELECT pg_advisory_xact_lock(hashtext($1))',[marker]);
  if ((await db.query('SELECT 1 FROM public._migrations WHERE filename=$1',[marker])).rows.length) return {alreadyInstalled:true};
  await db.query('LOCK TABLE public.courses,public.course_catalog,public.lessons,public.lesson_sections,public.practice_problems IN SHARE ROW EXCLUSIVE MODE');
  const catalog=(await db.query('SELECT course_id,slug FROM public.course_catalog')).rows;
  const ids = new Map(catalog.map(c=>[c.slug,c.course_id]));
  for (const key of ['java','databases','dsa','system-design','devops']) assert(ids.has(key),key);
  const old = (await db.query(`SELECT l.id,l.slug,cc.slug AS track,l.position,
      coalesce(max(s.position),0) AS last FROM public.lessons l
      JOIN public.course_catalog cc ON cc.course_id=l.course_id
      LEFT JOIN public.lesson_sections s ON s.lesson_id=l.id GROUP BY l.id,cc.slug`)).rows;
  const byKey = new Map(old.map(row=>[row.track+'/'+row.slug,row]));
  const counts = new Map();
  for(const row of old) counts.set(row.track,Math.max(counts.get(row.track)||0,row.position));
  const originals = old.filter(l=>l.track==='java');
  assert.equal(originals.length,javaOrder.length-lessons.filter(l=>l.track==='java').length);
  assert(originals.every(row=>javaOrder.includes(row.slug)));
  // Snapshot only identities and draft versions in transaction-local tables.
  await db.query('CREATE TEMP TABLE saved_progress ON COMMIT DROP AS SELECT user_id,lesson_id,completed_at,xp FROM public.lesson_completions');
  await db.query('CREATE TEMP TABLE saved_drafts ON COMMIT DROP AS SELECT user_id,problem_id,lock_version,updated_at FROM public.practice_drafts');
  await db.query(readFileSync(join(__dirname,'learning.sql'),'utf8'));

  const added=tracks.filter(t=>!ids.has(t.slug));
  for(const t of added) ids.set(t.slug,randomUUID());
  await insert(db,'courses',added.map(t=>({id:ids.get(t.slug),title:t.title,description:t.description,level:t.level.toLowerCase(),is_published:true})));
  await insert(db,'course_catalog',added.map(t=>({course_id:ids.get(t.slug),slug:t.slug,position:t.position,tags:t.tags,level_label:t.level})));
  await db.query(`UPDATE public.course_catalog SET position=position+100 WHERE slug IN ('react','javascript')`);
  await db.query(`UPDATE public.course_catalog cc SET position=t.position,level_label=t.level,tags=t.tags,updated_at=now()
    FROM jsonb_to_recordset($1) AS t(slug text,position int,level text,tags text[]) WHERE cc.slug=t.slug`,[JSON.stringify(tracks)]);
  await db.query(`UPDATE public.courses c SET title=t.title,description=t.description,level=lower(t.level),updated_at=now()
    FROM public.course_catalog cc JOIN jsonb_to_recordset($1) AS t(slug text,title text,description text,level text) ON t.slug=cc.slug
    WHERE c.id=cc.course_id AND (c.title,c.description,c.level) IS DISTINCT FROM (t.title,t.description,lower(t.level))`,[JSON.stringify(tracks)]);

  // Move existing positions out of range before interleaving new examples.
  await db.query('UPDATE public.lessons SET position=position+10000 WHERE course_id=$1',[ids.get('java')]);
  await db.query(`UPDATE public.lessons l SET position=s.n::int FROM unnest($2::text[]) WITH ORDINALITY s(slug,n)
    WHERE l.course_id=$1 AND l.slug=s.slug`,[ids.get('java'),javaOrder]);
  const now = new Date().toISOString();
  const sections=[];
  const fresh = lessons.map(({track,sections:blocks,...lesson})=>{
    const id=randomUUID();
    const position=track==='java' ? javaOrder.indexOf(lesson.slug)+1 : (counts.get(track)||0)+1;
    counts.set(track,position);
    blocks.forEach((s,i)=>sections.push({lesson_id:id,position:i+1,...s}));
    return {...lesson,id,course_id:ids.get(track),position,author:'BackendStack',published_at:now,is_published:true};
  });
  await insert(db,'lessons',fresh);
  for(const ext of extensions) {
    const from=byKey.get(ext.track+'/'+ext.slug);
    assert(from,ext.slug);
    ext.sections.forEach((s,i)=>sections.push({lesson_id:from.id,position:from.last+i+1,...s}));
  }
  await insert(db,'lesson_sections',sections);
  await db.query(`UPDATE public.lessons l SET updated_at=now(),read_time=GREATEST(2,ceil(lengths.words/130.0))::int || ' min read'
    FROM (SELECT lesson_id,sum(cardinality(regexp_split_to_array(content,'[[:space:]]+'))) AS words
      FROM public.lesson_sections WHERE lesson_id=ANY($1::uuid[]) GROUP BY lesson_id) lengths
    WHERE lengths.lesson_id=l.id`,[extensions.map(e=>byKey.get(e.track+'/'+e.slug).id)]);

  const order = new Map((await db.query('SELECT track_slug,max(position) AS last FROM public.practice_problems GROUP BY track_slug')).rows.map(row=>[row.track_slug,row.last]));
  await insert(db,'practice_problems',exercises.map(item=>{
    const position=(order.get(item.track)||0)+1;
    order.set(item.track,position);
    return {id:item.id,track_slug:item.track,position,company:'BackendStack',company_url:item.resource,
      resource_url:item.resource,topics:item.topics,is_published:true};
  }));
  await insert(db,'problem_versions',exercises.map(({id,title,difficulty,kind,task,description,examples,constraints,hints,starter,solution,reference_code})=>
    ({problem_id:id,revision:1,title,difficulty,kind,task,description,examples,constraints,hints,starter,solution,reference_code})));
  await insert(db,'practice_cases',exercises.flatMap(item=>item.checks.map((test,i)=>({problem_id:item.id,revision:1,position:i+1,...test}))));
  await db.query('UPDATE public.problem_versions SET published_at=now() WHERE problem_id=ANY($1::text[]) AND revision=1',[exercises.map(e=>e.id)]);
  const quizRows=quizzes.map(q=>({id:randomUUID(),course_id:ids.get(q.track),title:q.title,is_published:true}));
  await insert(db,'quizzes',quizRows);
  await insert(db,'quiz_questions',quizzes.flatMap((quiz,i)=>quiz.questions.map(q=>({quiz_id:quizRows[i].id,...q}))));
  await insert(db,'interview_questions',questions.map((q,i)=>({...q,position:i+10,is_published:true})));
  await insert(db,'articles',articles.map(item=>({...item,published_at:now})));

  const check=await db.query(`SELECT
    NOT EXISTS(TABLE saved_progress EXCEPT SELECT user_id,lesson_id,completed_at,xp FROM public.lesson_completions) AS progress,
    NOT EXISTS(TABLE saved_drafts EXCEPT SELECT user_id,problem_id,lock_version,updated_at FROM public.practice_drafts) AS drafts,
    (SELECT count(*)::int FROM public.lessons WHERE course_id=$1 AND is_published) AS java,
    (SELECT count(*)::int FROM public.course_catalog cc JOIN public.courses c ON c.id=cc.course_id
      WHERE cc.slug=ANY($2::text[]) AND c.is_published AND EXISTS(SELECT FROM public.lessons l WHERE l.course_id=c.id AND l.is_published)) AS modules`,
    [ids.get('java'),tracks.map(t=>t.slug)]);
  assert.deepEqual(check.rows[0],{progress:true,drafts:true,java:60,modules:20});
  await db.query('INSERT INTO public._migrations(filename) VALUES ($1)',[marker]);
  return {...check.rows[0],newLessons:fresh.length,extended:extensions.length,practice:exercises.length,
    articles:articles.length,quizzes:quizRows.length,interviews:questions.length};
}
async function install(db) {
  // Each release has its own marker so existing installations can advance.
  const reservation = await installReservation(db);
  const databases = await installDatabaseCourses(db, insert);
  return { reservation, databases, alreadyInstalled: !!(reservation.alreadyInstalled && databases.alreadyInstalled) };
}

async function main() {
  require('dotenv').config({quiet:true});
  const pool=require('../../src/config/migrations.cjs');
  const db=await pool.connect();
  try {
    assert(db.connection.stream.authorized,'Missing verified TLS');
    await db.query('BEGIN');
    const result=await install(db);
    console.log(result);
    const apply=process.argv.includes('--apply') && !result.alreadyInstalled;
    await db.query(apply?'COMMIT':'ROLLBACK');
    console.log(apply?'Committed curriculum':'No changes committed');
  } catch(error) {
    await db.query('ROLLBACK');
    throw error;
  } finally { db.release(); await pool.end(); }
}
if(require.main===module) main().catch(e=>{
  console.error('Curriculum migration stopped',e.code || e.name,e.constraint||'',e.position||'',e.code==='ERR_ASSERTION'?e.message:'');
  process.exitCode=1;
});
module.exports={install};

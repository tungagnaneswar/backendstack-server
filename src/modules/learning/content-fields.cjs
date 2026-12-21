'use strict';

const { requireValue } = require('./learning.cjs');
const field = (key, label, type = 'text', extra = {}) => ({ key, label, type, ...extra });
const optional = (key, label, type) => field(key, label, type, { optional: true });
const select = (key, label, choices) => field(key, label, 'select', { choices });
const group = (key, label, fields, min = 1, max = 100) => field(key, label, 'group', { fields, min, max });
const title = field('title', 'Title');
const slug = field('slug', 'URL slug', 'slug', { hint: 'Use lowercase letters, numbers and hyphens.' });
const description = field('description', 'Description', 'textarea');
const position = field('position', 'Display order', 'number', { hint: 'Smaller numbers appear first.' });
const tags = optional('tags', 'Tags', 'tags');
const readTime = field('read_time', 'Reading time', 'text', { initial: '5 min read' });
const category = field('category', 'Category');
const course = select('course_id', 'Course', []);
const resourceCategories = ['DSA & Roadmaps','Java & Backend','Frontend & UI','SQL & Databases',
  'AI & Coding Tools','Cloud & Hosting','APIs & DevTools','Auth, Email & Payments'];

const definitions = {
  resources: [title, field('url','Resource URL','url'), select('category','Category',resourceCategories),
    description, tags, select('pricing','Pricing',['Free','Freemium','Open Source']), position],
  courses: [title, slug, optional('description','Description','textarea'),
    select('level','Level',['beginner','intermediate','advanced']), optional('level_label','Level label'),
    optional('icon','Icon name'), tags, position,
    field('price','Price','decimal',{ initial: 0 }), optional('duration_hours','Duration in hours','decimal'),
    optional('thumbnail_url','Thumbnail URL','link')],
  lessons: [course, title, slug, description, category, field('author','Author'), readTime,
    optional('keywords','Keywords','tags'), position,
    group('sections','Section',[title,field('content','Lesson text (Markdown)','textarea')])],
  interviews: [category, field('question','Interview question','textarea'), field('answer','Answer','textarea'),
    optional('example','Example','textarea'), field('voice_points','Voice practice key points','lines',
      { optional:true, hint:'Leave empty for a reading question. Add one point per line for voice practice.' }), position],
  jobs: [title,field('company','Company'),field('location','Location'),
    select('type','Job type',['Full-time','Internship','Off-Campus Drive']),field('experience','Experience'),
    optional('salary','Salary'),optional('batch','Batch'),
    select('source','Source',['LinkedIn','Twitter/X','Official Career Portal','Wellfound']),
    field('source_url','Application URL','url'), optional('posted_at','Posted on','date'),
    optional('deadline','Deadline','date'), description, optional('requirements','Requirements','lines'),
    tags,field('verified','Verified','boolean'),field('featured','Featured','boolean')],
  articles: [title,slug,field('excerpt','Excerpt','textarea'),field('author_name','Author'),
    field('author_role','Author role'),readTime,tags,position,optional('summary','Summary','textarea'),
    group('sections','Section',[
      select('type','Format',['paragraphs','bullets','steps','quote','callout','image']),
      optional('heading','Heading, attribution or image alt text'),
      field('text','Content','textarea',{hint:'Use one paragraph or list item per line. For images, enter an image URL.'}),
    ])],
  quizzes: [title,{...course,optional:true,hint:'Leave blank for a general quiz.'},
    group('questions','Question',[field('prompt','Question','textarea'),field('options','Answer options','lines'),
      field('answer','Correct option number','number',{ initial:1, hint:'Enter 1 for the first option, 2 for the second, and so on.' }),
      optional('explanation','Explanation','textarea')])],
  problems: [title,select('track_slug','Practice track',[]), select('difficulty','Difficulty',['Easy','Medium','Hard']),
    select('kind','Exercise type',['review','java','sql']),field('company','Company'),field('company_url','Company URL','url'),
    field('resource_url','Resource link','link'),field('topics','Topics','tags'),position,
    field('task','Task','textarea'),description,
    group('examples','Example',[field('input','Input','textarea'),field('output','Output','textarea'),
      field('explanation','Explanation','textarea')],2,2),
    field('constraints','Constraints','lines'),field('hints','Two hints','lines'),
    field('starter','Starter code or prompt','textarea'),field('solution','Solution','textarea'),
    optional('review_criteria','Review criteria','lines'), optional('reference_code','Java reference code','textarea'),
    group('cases','Test case',[field('name','Name'),field('input','Java expression or SQL setup','textarea'),
      field('expected','Expected result','textarea',{hint:'Java expression or SQL rows such as [[1,2],[3,4]].'})],0)],
};

async function fieldsFor(name, rows) {
  const fields = definitions[name];
  if (name === 'lessons' || name === 'quizzes') {
    const choices = await rows('SELECT * FROM bs.course_choices()');
    return fields.map(f => f.key === 'course_id' ? {...f, choices} : f);
  }
  if (name === 'problems') {
    const choices = await rows('SELECT slug AS value,label FROM practice_tracks ORDER BY position');
    return fields.map(f => f.key === 'track_slug' ? {...f, choices} : f);
  }
  return fields;
}

function text(value, max, label) {
  requireValue(typeof value === 'string' && value.trim() && !value.includes('\0') && value.length <= max,
    'Check ' + label + ' (up to ' + max + ' characters).');
  return value.trim();
}

function parse(f, value) {
  const invalid = 'Check ' + f.label + '.';
  if (f.type === 'group') {
    requireValue(Array.isArray(value) && value.length >= f.min && value.length <= f.max, invalid);
    return value.map(row => readFields(f.fields,row));
  }
  if (f.type === 'boolean') {
    requireValue(typeof value === 'boolean',invalid);
    return value;
  }
  if (['tags','lines'].includes(f.type)) {
    if (f.optional && value == null) return [];
    requireValue(Array.isArray(value) && (f.optional || value.length) && value.length <= (f.type === 'tags' ? 20 : 100), invalid);
    const list = value.map(item => text(item,f.type === 'tags' ? 100 : 4000,f.label));
    return f.type === 'tags' ? [...new Set(list)] : list;
  }
  if (f.optional && (value == null || value === '')) return null;
  if (f.type === 'number') {
    requireValue(Number.isInteger(value) && value > 0 && value <= 2147483647, invalid);
    return value;
  }
  if (f.type === 'decimal') {
    requireValue(Number.isFinite(value) && value >= 0 && value <= (f.key === 'price' ? 99999999.99 : 9999.9),invalid);
    return value;
  }
  if (f.type === 'select') {
    requireValue(f.choices.some(c => (c.value ?? c) === value), invalid);
    return value;
  }
  const str = text(value,f.type === 'textarea' ? 100000 : f.type === 'text' ? 255 : 2048,f.label);
  if (f.type === 'slug') requireValue(/^[a-z0-9][a-z0-9-]{0,159}$/.test(str),invalid);
  if (f.type === 'date') requireValue(/^\d{4}-\d{2}-\d{2}$/.test(str) && Number.isFinite(Date.parse(str)) &&
    new Date(str).toISOString().startsWith(str),invalid);
  if (f.type === 'link' && /^\/(?![\/\\])/.test(str) && !/[\r\n\t]/.test(str)) return str;
  if (f.type === 'url' || f.type === 'link') {
    const url = URL.canParse(str) && new URL(str);
    requireValue(url && ['http:', 'https:'].includes(url.protocol) && !url.username && !url.password &&
      url.href.length <= 2048, 'Enter an HTTP or HTTPS URL without credentials.');
    return url.href;
  }
  return str;
}

function readFields(fields, body) {
  requireValue(body && typeof body === 'object' && !Array.isArray(body));
  return Object.fromEntries(fields.map(f => [f.key,parse(f,body[f.key])]));
}

module.exports = { fieldsFor, readFields };

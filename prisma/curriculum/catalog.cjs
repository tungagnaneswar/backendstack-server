'use strict';
const { readFileSync } = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const tracks = require('./tracks.cjs');
const core = require('./java.cjs');
const foundations = require('./foundations.cjs');
const exercises = require('./practice.cjs');
const { program } = require('./program.cjs');
const labs = {...require('./engineering.cjs'), ...require('./services.cjs'), ...require('./operations.cjs')};

const project = '[Download the Java 21 reservation lab](/labs/reservation-lab.zip)';
const section = (anchor,title,content) => ({anchor,title,content});
const block = (kind,value) => ['```'+kind,value,'```'].join('\n');
const read = file => readFileSync(path.join(__dirname,'reservation-lab',file),'utf8').trim();
const java = file => read('src/main/java/dev/backendstack/lab/'+file+'.java');
const snippets = {
  'start-lab': ['Lab setup','text',read('src/main/resources/application.properties')],
  'entity-identity': ['Book.java','java',java('Book')],
  'rollback': ['Reservations.java','java',java('Reservations')],
  'request-path': ['ReservationApi.java','java',java('ReservationApi')],
  'competition': ['ReservationTest.java','java',read('src/test/java/dev/backendstack/lab/ReservationTest.java')],
  'retry-index': ['schema.sql','sql',read('src/main/resources/schema.sql')],
  'container': ['Dockerfile','dockerfile',read('Dockerfile')],
  'configuration': ['compose.yaml','yaml',read('compose.yaml')],
  'outbox-index': ['Compare the plan in a disposable database','sql','EXPLAIN (ANALYZE, BUFFERS) SELECT reservation_id\nFROM outbox WHERE published_at IS NULL\nORDER BY reservation_id LIMIT 20;'],
  'affected-rows': ['Inside the lab transaction','java',java('Reservations').split('        int changed')[1].split('        long id')[0].replace(/^/,'int changed').trim()],
  'absent-value': ['The GET handler','java',java('ReservationApi').split('    @GetMapping("/books/{book}")')[1].split('@PostMapping')[0].trim()],
  'identity': ['From the authenticated principal to the service','java',java('ReservationApi').split('    @PostMapping')[1].replace(/^/,'@PostMapping').slice(0,-2)],
  'outbox-write': ['Check committed rows in the lab','sql','SELECT r.id, r.book_id, o.published_at\nFROM reservations r JOIN outbox o ON o.reservation_id = r.id\nORDER BY r.id;'],
  'n-plus-one': ['A projection for the lab schema','sql','SELECT r.id, b.id AS book_id, b.available\nFROM reservations r JOIN books b ON b.id = r.book_id\nORDER BY r.id DESC LIMIT 10;'],
  'cursor': ['Page after a known receipt in the lab','sql',"SELECT id,created_at FROM reservations WHERE reader='isha'\nAND (created_at,id) < (TIMESTAMPTZ '2027-01-01 00:00:00+00', 42)\nORDER BY created_at DESC,id DESC LIMIT 10;"],
};
const related = {
  'advanced-java':'java/collections-and-generics',jvm:'java/how-java-works-internally',concurrency:'databases/isolation-and-locks',
  dsa:'java/list-removal',databases:'jdbc/affected-rows',jdbc:'databases/jdbc-and-connection-pools',hibernate:'databases/orm-query-count',
  'spring-core':'java/dependency-injection','spring-boot':'databases/reservation-api-project','spring-security':'spring-boot/request-path',
  rest:'databases/retry-index',testing:'spring-boot/rollback',microservices:'spring-boot/outbox-write',kafka:'databases/outbox-index',
  redis:'concurrency/check-then-act',lld:'java/enum-state','system-design':'concurrency/pool-budget',
  devops:'spring-boot/configuration',production:'jdbc/connection-ownership',
};

function experiment(code,output,question,answer) {
  return [
    section('lab-run','Predict the output','Save as Demo.java and run `java Demo.java` with JDK 21. Predict each line first.\n\n'+block('java',program(code))),
    section('lab-output','Check your result',block('text',output)+'\n\n'+question),
    section('lab-review','Explain your reasoning',answer+'\n\n[Java language guide](https://dev.java/learn/)'),
  ];
}
const stages = {
  'java':'first-java-program','advanced-java':'variance','jvm':'retained-heap',concurrency:'check-then-act',
  dsa:'waitlist',databases:'introduction-to-sql-databases',jdbc:'bind-values',hibernate:'entity-identity',
  'spring-core':'wiring','spring-boot':'start-lab','spring-security':'identity',rest:'create-contract',testing:'junit',
  microservices:'boundary',kafka:'partition-key',redis:'cache-aside',lld:'contract','system-design':'introduction-to-system-design',
  devops:'container',production:'latency',
};
const next = track => {
  const target=tracks[track.position];
  return target ? '[Continue to '+target.title+'](/courses/'+target.slug+'/'+stages[target.slug]+')' : '[Review your interview answers](/interview-prep)';
};
const practiceLink = (track,slug) => {
  const item=exercises.find(item=>item.resource==='/courses/'+track+'/'+slug);
  return item ? '[Practice: '+item.title+'](/practice/'+item.track+'/'+item.id+')' : '';
};
const links = (...items)=>items.filter(Boolean).join('\n\n');
function lesson(track,slug,title,description,sections) {
  const words=sections.map(s=>s.content).join(' ').split(/\s+/).length;
  return {track:track.slug, slug,title,description,sections,category:track.title, keywords:[title,...track.tags],
    read_time:Math.max(2,Math.ceil(words/115))+' min read'};
}
const javaOrder = [
  'java','first-java-program','what-is-java','features-of-java','jvm-vs-jre-vs-jdk','how-java-works-internally',
  'variables-and-decisions','primitive-width','integer-division','money-decimals','checked-overflow','boolean-guards','switch-expressions',
  'arrays-loops-methods','bounds','copy-array','pass-by-value','oop-concepts-in-java','class-vs-object','constructor-in-java',
  'scope-and-shadowing','static-members','final-references','control-constructors-in-java','encapsulation-in-java','inheritance-in-java',
  'interface-vs-abstract-class','method-overloading-vs-overriding','polymorphism-in-java','abstraction-in-java','enum-state',
  'string-in-java','text-normalization','unicode-titles','string-builder','null-unboxing','exception-handling-in-java','records-and-equality',
  'value-keys','collections-and-generics','list-removal','safe-filter','compare-ties','lambdas-and-streams','parse-date','time-zone',
  'duration','uuid-keys','java-file-io','multithreading-in-java','atomic-inventory','virtual-threads-java-21','http-request-response',
  'jdbc-prepared-statements','dependency-injection','spring-boot-rest-api','spring-transactions','spring-validation-errors','test-boundaries',
  'spring-boot-integration-tests',
];

function build() {
  const lessons=[], extensions=[], quizzes=[], questions=[];
  const javaTrack=tracks[0];
  for (const [slug,title,code,output,q,a] of core) {
    const sections=experiment(code,output,q,a);
    sections[0].title=title;
    sections[2].content=links(sections[2].content,practiceLink('java',slug),
      slug==='spring-boot-integration-tests' ? links(project,next(javaTrack)) : '');
    extensions.push({track:'java',slug,sections});
    questions.push({category:'java',question:title+'. '+q,answer:a,example:code});
  }
  for (const [slug,title,description,code,output,q,a] of foundations) {
    const sections=experiment(code,output,q,a);
    sections[2].content=links(sections[2].content,practiceLink('java',slug));
    lessons.push(lesson(javaTrack,slug,title,description,sections));
    questions.push({category:'java',question:description+' '+q,answer:a,example:code});
  }
  assert.deepEqual([...javaOrder].sort(),[...core,...foundations].map(row=>row[0]).sort());
  const javaQuiz=[
    ['Two different String objects contain the same ISBN. Which comparison checks their text?','a.equals(b)','a == b','Reference equality can differ when two objects contain equal text.'],
    ['How many pages do 21 books need at ten books per page?','3','2','The last book still needs its own page.'],
    ['What does List.copyOf protect when its elements are mutable?','List structure','All fields of every element','The snapshot contains the same element references.'],
    ['Which mechanism can guard stock across two independent JVMs?','A conditional database update','A separate AtomicInteger in each JVM','The two processes must coordinate at a shared owner.'],
    ['Which type models the instant when a reader submits a request?','Instant','LocalDate','LocalDate describes a calendar day and has no time of day or zone.'],
  ];
  function quiz(track,choices) {
    quizzes.push({track:track.slug,title:track.title+' · Check your reasoning',questions:choices.map(([prompt,right,wrong,explanation],index)=>{
      const correct_index=(index+track.position)%2;
      return {position:index+1,prompt,options:correct_index?[wrong,right]:[right,wrong],correct_index,explanation};
    })});
  }
  quiz(javaTrack,javaQuiz);
  for(const track of tracks.slice(1)) {
    const cases=labs[track.slug];
    const choices=[];
    for(const [slug,title,situation,flow,model,prompt,right,wrong,answer] of cases) {
      const snippet=snippets[slug];
      const sections=[
        section('situation','The problem',situation),
        section('trace','Trace what happens',block('text',flow)+'\n\n'+model),
      ];
      if(snippet) sections.push(section('source',snippet[0],block(snippet[1],snippet[2])));
      sections.push(section('challenge','Make a decision',prompt+'\n\n- '+[right,wrong].sort().join('\n- ')),
        section('review','Check your reasoning','**'+right+'**\n\n'+answer),
        section('deeper','Try it in context',links(practiceLink(track.slug,slug),
          '[Related lesson](/courses/'+related[track.slug]+')', '[Reference for '+track.title+']('+track.reference+')',
          snippet ? project : '',slug===cases.at(-1)[0] ? links('[Test your understanding](/quizzes)',next(track)) : '')));
      lessons.push(lesson(track,slug,title,situation,sections));
      choices.push([situation+' '+prompt,right,wrong,answer]);
      questions.push({category:track.title,question:situation+' '+prompt,answer:right+'. '+answer,example:flow});
    }
    quiz(track,choices);
  }
  const bridge='In the SQL exercises, readers have numeric IDs and the tables include reader_id. The Java 21 project uses the authenticated reader name instead. Both use books.available and reservations.book_id. In the earlier one-book Java examples book.stock maps to books.available. Keep the two databases separate.';
  extensions.push({track:'databases',slug:'reservation-api-project',sections:[
    section('full-project','Move to the Spring Boot lab',links(bridge,project,'[Follow the setup guide](/courses/spring-boot/start-lab)'))]});
  return {tracks,javaOrder,lessons,extensions,quizzes,questions,exercises};
}
module.exports={build};

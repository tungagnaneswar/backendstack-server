'use strict';

const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const { PGlite } = require('@electric-sql/pglite');
const { program } = require('./program.cjs');
const examples = [...require('./java.cjs'), ...require('./foundations.cjs').map(([id,title,,...rest])=>[id,title,...rest])];
const exercises = require('./practice.cjs');

async function verify() {
  const tmp = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'backendstack-examples-'));
  const db = new PGlite();
  try {
    const java = exercises.filter(item => item.kind === 'java');
    const source = examples.map((row, i) => program(row[2]).replace('public class Demo', 'class Demo'+i)
      .replace('import java.util.*;', '')).join('\n');
    const main = examples.map((row,i)=>'System.out.println("##'+row[0]+'"); Demo'+i+'.main(args);').join('\n');
    const checks = java.flatMap(item => item.checks.map(({input, expected}) =>
      'if (!Objects.deepEquals('+input+', '+expected+')) throw new AssertionError("'+item.id+'");'));
    fs.writeFileSync(path.join(tmp,'Check.java'), 'import java.util.*;\n'+source+
      '\nclass Check {\n'+java.map(item=>item.answer).join('\n')+
      '\npublic static void main(String[] args) throws Exception {\n'+main+'\n'+checks.join('\n')+'\n}}');
    execFileSync('javac',['--release','21','-encoding','UTF-8','Check.java'],{cwd:tmp});
    const actual = execFileSync('java',['-Dstdout.encoding=UTF-8','-cp','.','Check'],{cwd:tmp,encoding:'utf8'}).replaceAll('\r','');
    assert.equal(actual,examples.map(([slug,,,result])=>'##'+slug+'\n'+result+'\n').join(''));
    console.log('Verified',examples.length,'Java examples and',checks.length,'Java practice checks');
    let count = 0;
    for(const problem of exercises.filter(item=>item.kind==='sql')) {
      for(const test of problem.checks) {
        await db.exec(test.input);
        const { rows } = await db.query(problem.answer, [], {rowMode:'array'});
        assert.deepEqual(rows.map(row=>row.map(Number)),test.expected,problem.id+' / '+test.name);
        count++;
      }
    }
    console.log('Verified',count,'SQL practice checks');
  } finally {
    await db.close();
    fs.rmSync(tmp,{recursive:true,force:true});
  }
}

verify().catch(error=>{console.error(error.message.slice(0,850));process.exitCode=1});

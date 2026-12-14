// Preflight 端到端验证脚本（Node 版，避开 PowerShell 的 JSON 序列化问题）
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

const BASE = process.env.PF_BASE || 'http://127.0.0.1:8083/api';
const FIXTURES = path.join(__dirname, 'fixtures');

let teacherToken = '';
let courseId = 0, courseCode = '', assignId = 0;

async function api(method, url, body, token, isForm) {
  const headers = {};
  if (token) headers['Authorization'] = 'Bearer ' + token;
  let payload;
  if (isForm) {
    payload = body;
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json; charset=utf-8';
    payload = JSON.stringify(body);
  }
  const res = await fetch(BASE + url, { method, headers, body: payload });
  const text = await res.text();
  let json;
  try { json = JSON.parse(text); } catch { json = { raw: text }; }
  return json;
}

async function upload(url, filePath, token) {
  const buf = fs.readFileSync(filePath);
  const form = new FormData();
  form.append('file', new Blob([buf], { type: 'application/zip' }), path.basename(filePath));
  const res = await fetch(BASE + url, {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + token },
    body: form,
  });
  return await res.json();
}

async function waitDone(sid, token) {
  for (let i = 0; i < 90; i++) {
    await new Promise(r => setTimeout(r, 2000));
    const s = await api('GET', '/submissions/' + sid, undefined, token);
    if (s.data && (s.data.status === 'DONE' || s.data.status === 'FAILED')) return s.data;
    if (s.data && s.data.progress) {
      process.stdout.write(`  ..${s.data.status}(${s.data.progress.current}/${s.data.progress.total}) `);
    }
  }
  throw new Error('等待超时');
}

const markOf = s => ({ pass: '[通过]', fail: '[失败]', warn: '[警告]', skipped: '[跳过]' }[s] || s);

(async () => {
  console.log('################ 第一步：教师端准备 ################');
  await api('POST', '/auth/register', { email: 'teacher@demo.com', password: 'Teacher123', name: '黄老师', role: 'TEACHER' });
  let r = await api('POST', '/auth/login', { email: 'teacher@demo.com', password: 'Teacher123' });
  teacherToken = r.data.token;
  console.log('教师登录成功');

  r = await api('POST', '/courses', { name: '2026-2027-1 Java Web 实训', term: '2026-2027-1', description: '期末考核演示' }, teacherToken);
  courseId = r.data.id;
  courseCode = r.data.code;
  console.log(`课程ID=${courseId}  课程码=${courseCode}`);

  r = await api('POST', `/courses/${courseId}/assignments`, {
    title: '实验9-1 后端骨架验收',
    description: '检查编译、数据源、README、node_modules、建表脚本',
    allowLate: true,
    maxSizeMb: 20,
  }, teacherToken);
  assignId = r.data.id;
  console.log(`作业ID=${assignId}`);

  const yaml = fs.readFileSync(path.join(FIXTURES, 'spec-demo.yml'), 'utf8');
  r = await api('POST', `/assignments/${assignId}/specs`, { yamlContent: yaml }, teacherToken);
  if (r.code !== 200) { console.log('发布清单失败:', JSON.stringify(r)); process.exit(1); }
  console.log(`发布清单 v${r.data.version}，${r.data.checkCount} 条检查`);

  console.log('\n################ 第二步：学生加入 ################');
  const students = [
    { email: 'stu1@demo.com', name: '张同学', no: '2026001' },
    { email: 'stu2@demo.com', name: '李同学', no: '2026002' },
    { email: 'stu3@demo.com', name: '王同学', no: '2026003' },
  ];
  const tokens = {};
  for (const s of students) {
    await api('POST', '/auth/register', { email: s.email, password: 'Student123', name: s.name, role: 'STUDENT', studentNo: s.no });
    const lg = await api('POST', '/auth/login', { email: s.email, password: 'Student123' });
    tokens[s.email] = lg.data.token;
    await api('POST', '/courses/join', { code: courseCode }, lg.data.token);
    console.log(`  ${s.name} 已加入`);
  }

  console.log('\n################ 第三步：提交合格工程 good.zip ################');
  let up = await upload(`/assignments/${assignId}/submissions`, path.join(FIXTURES, 'good.zip'), tokens['stu1@demo.com']);
  if (up.code !== 200) { console.log('上传失败:', JSON.stringify(up)); process.exit(1); }
  const subGood = up.data.submissionId;
  console.log(`提交ID=${subGood}，执行中...`);
  const st1 = await waitDone(subGood, tokens['stu1@demo.com']);
  console.log(`\n结果：状态=${st1.status} 得分=${st1.score} 通过=${st1.passedCount}/${st1.errorTotal}`);

  let res = await api('GET', `/submissions/${subGood}/results`, undefined, tokens['stu1@demo.com']);
  console.log('\n--- 逐条报告 ---');
  for (const c of res.data.results) {
    console.log(`  ${markOf(c.status)} ${c.name.padEnd(20)} ${c.durationMs}ms`);
    if (c.status !== 'pass' && c.outputSummary) {
      console.log('        → ' + c.outputSummary.split('\n')[0]);
    }
  }

  console.log('\n################ 第四步：提交不合格工程 bad.zip ################');
  console.log('等待 62 秒（频率限制）...');
  await new Promise(r => setTimeout(r, 62000));
  up = await upload(`/assignments/${assignId}/submissions`, path.join(FIXTURES, 'bad.zip'), tokens['stu2@demo.com']);
  if (up.code !== 200) { console.log('上传失败:', JSON.stringify(up)); process.exit(1); }
  const subBad = up.data.submissionId;
  console.log(`提交ID=${subBad}，执行中...`);
  const st2 = await waitDone(subBad, tokens['stu2@demo.com']);
  console.log(`\n结果：状态=${st2.status} 得分=${st2.score} 通过=${st2.passedCount}/${st2.errorTotal}`);

  let res2 = await api('GET', `/submissions/${subBad}/results`, undefined, tokens['stu2@demo.com']);
  console.log('\n--- 逐条报告 ---');
  for (const c of res2.data.results) {
    console.log(`  ${markOf(c.status)} ${c.name.padEnd(20)}`);
    if (c.status !== 'pass' && c.outputSummary) {
      console.log('        → ' + c.outputSummary.split('\n')[0]);
    }
  }

  console.log('\n################ 第五步：教师端全班分布 ################');
  const stat = await api('GET', `/assignments/${assignId}/stats`, undefined, teacherToken);
  const d = stat.data;
  console.log(`总学生=${d.totalStudents}  已提交=${d.submittedCount}  平均分=${d.avgScore}  通过率=${d.passRate}%`);
  console.log('未提交：' + (d.notSubmitted.map(x => `${x.name}(${x.studentNo})`).join('、') || '无'));
  console.log('\n检查项分布（按失败人数降序）：');
  for (const c of d.checkStats) {
    console.log(`  ${c.name.padEnd(20)} 通过${c.passCount}  失败${c.failCount}  失败率${c.failRate}%`);
  }
  console.log(`\n【教学提示】${d.teachingHint}`);

  console.log('\n################ 第六步：AI 降级解释 ################');
  const failed = res2.data.results.find(c => c.status === 'fail');
  if (failed) {
    console.log(`对失败项「${failed.name}」请求解释：`);
    const ex = await api('POST', `/check-results/${failed.id}/explain`, {}, tokens['stu2@demo.com']);
    console.log('  模式=' + ex.data.mode);
    for (const a of ex.data.advice) console.log('  · ' + a);
  }

  console.log('\n################ 第七步：课后复习建议 ################');
  const rep = await api('POST', `/assignments/${assignId}/report`, {}, teacherToken);
  console.log('摘要：' + rep.data.summary);
  console.log('重点：');
  for (const f of rep.data.focusPoints) {
    console.log(`  ${f.order}. ${f.title} —— ${f.evidence}`);
  }

  console.log('\n################ 全部完成 ################');
  console.log('后端地址: http://127.0.0.1:8083');
  console.log('健康检查: http://127.0.0.1:8083/api/health');
  console.log('教师账号: teacher@demo.com / Teacher123');
  console.log('学生账号: stu1@demo.com / Student123');
  console.log('课程码: ' + courseCode);
})().catch(e => { console.error('脚本异常:', e); process.exit(1); });

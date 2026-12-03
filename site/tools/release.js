#!/usr/bin/env node
/* مصروفي: ختم الإصدار.  الاستخدام:
     node tools/release.js 1.3.1      -> يحدّث الرقم + بصمة البناء في index.html و sw.js و version.json
     node tools/release.js --check    -> يتحقق إن الثلاثة متطابقين (يفشل لو لأ)
   بصمة البناء = SHA-256 لمحتوى index.html، فأي تغيير في الصفحة يغيّر البصمة ويغيّر sw.js (فيتكتشف التحديث). */
const fs=require('fs'),crypto=require('crypto'),path=require('path');
const root=path.join(__dirname,'..'), f=n=>path.join(root,n), rd=n=>fs.readFileSync(f(n),'utf8');
const buildOf=html=>crypto.createHash('sha256').update(html.replace(/APP_BUILD='[^']*'/,"APP_BUILD='__BUILD__'")).digest('hex').slice(0,10);
const grab=(s,re)=>{const m=s.match(re);return m&&m[1];};
function state(){
  const html=rd('index.html'),sw=rd('sw.js'),ver=JSON.parse(rd('version.json'));
  return {html,sw,ver,appV:grab(html,/APP_VERSION='([^']*)'/),appB:grab(html,/APP_BUILD='([^']*)'/),swV:grab(sw,/const V='masroofy-([^']*)'/),calc:buildOf(html)};
}
if(process.argv[2]==='--check'){
  const s=state(), errs=[];
  if(s.ver.version!==s.appV)errs.push(`version.json (${s.ver.version}) != index.html (${s.appV})`);
  if(s.ver.build!==s.appB)errs.push(`version.json build (${s.ver.build}) != index.html build (${s.appB})`);
  if(s.appB!==s.calc)errs.push(`index.html build (${s.appB}) != hash of its content (${s.calc}) -> شغّل release.js`);
  if(s.swV!==`${s.appV}-${s.appB}`)errs.push(`sw.js (${s.swV}) != ${s.appV}-${s.appB}`);
  if(errs.length){console.error('FAIL\n'+errs.join('\n'));process.exit(1);} console.log('OK  version',s.appV,'build',s.appB); process.exit(0);
}
const v=process.argv[2]; if(!/^\d+\.\d+\.\d+$/.test(v||'')){console.error('usage: node tools/release.js X.Y.Z | --check');process.exit(2);}
let html=rd('index.html'); const today=new Date().toISOString().slice(0,10);
html=html.replace(/APP_VERSION='[^']*'/,`APP_VERSION='${v}'`).replace(/APP_BUILT='[^']*'/,`APP_BUILT='${today}'`);
const b=buildOf(html); html=html.replace(/APP_BUILD='[^']*'/,`APP_BUILD='${b}'`);
fs.writeFileSync(f('index.html'),html);
let sw=rd('sw.js'); sw=sw.replace(/const V='masroofy-[^']*'/,`const V='masroofy-${v}-${b}'`); fs.writeFileSync(f('sw.js'),sw);
const ver=JSON.parse(rd('version.json')); ver.version=v; ver.build=b; ver.built=today; fs.writeFileSync(f('version.json'),JSON.stringify(ver,null,1)+'\n');
console.log('stamped',v,b);

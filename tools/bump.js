#!/usr/bin/env node
/* ختم نسخة جديدة في مكان واحد:
     node tools/bump.js --site 1.7.0           نسخة الموقع (index.html + sw.js + version.json) + ملاحظات اختيارية: --notes "سطر;سطر"
     node tools/bump.js --android 2.0.0-alpha5 نسخة الأندرويد (version.properties) وversionCode بيزيد 1 تلقائيًا
     الاتنين مع بعض مسموح. بعد كده: git add -A && git commit -m "..." && git push  ← والباقي أوتوماتيك. */
const fs=require('fs'),path=require('path'),cp=require('child_process');
const root=path.join(__dirname,'..'),a=process.argv.slice(2),get=k=>{const i=a.indexOf(k);return i<0?null:a[i+1];};
const site=get('--site'),and=get('--android'),notes=get('--notes');
if(!site&&!and){console.error('usage: node tools/bump.js [--site X.Y.Z] [--android NAME] [--notes "a;b"]');process.exit(2);}
if(site){
  if(notes){const f=path.join(root,'site/version.json'),v=JSON.parse(fs.readFileSync(f,'utf8'));v.notes=notes.split(';').map(s=>s.trim()).filter(Boolean);fs.writeFileSync(f,JSON.stringify(v,null,1)+'\n');}
  cp.execFileSync('node',[path.join(root,'site/tools/release.js'),site],{stdio:'inherit'});
  cp.execFileSync('node',[path.join(root,'site/tools/release.js'),'--check'],{stdio:'inherit'});
}
if(and){
  const f=path.join(root,'version.properties');let s=fs.readFileSync(f,'utf8');
  const code=+(s.match(/androidVersionCode=(\d+)/)||[])[1]+1;
  s=s.replace(/androidVersionName=.*/,'androidVersionName='+and).replace(/androidVersionCode=\d+/,'androidVersionCode='+code);
  fs.writeFileSync(f,s);console.log('android',and,'code',code);
}

#!/usr/bin/env node
/* بيتشغّل في GitHub Actions بعد بناء الـAPK: بيكتب site/android-latest.json اللي التطبيق بيفحصه.
   usage: node tools/make-android-latest.js <owner/repo> */
const fs=require('fs'),path=require('path');
const root=path.join(__dirname,'..'),p=fs.readFileSync(path.join(root,'version.properties'),'utf8');
const g=k=>(p.match(new RegExp(k+'=(.*)'))||[])[1].trim(),repo=process.argv[2],name=g('androidVersionName');
const site=JSON.parse(fs.readFileSync(path.join(root,'site/version.json'),'utf8'));
const j={versionCode:+g('androidVersionCode'),versionName:name,apkUrl:`https://github.com/${repo}/releases/download/android-v${name}/masroofy-${name}.apk`,notes:(site.notes||[]).slice(0,3).join(' • ')};
fs.writeFileSync(path.join(root,'site/android-latest.json'),JSON.stringify(j,null,1)+'\n');console.log(j);

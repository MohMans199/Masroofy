/* مصروفي service worker — أوفلاين أولًا.
   - التطبيق كله (الصفحة، الإعدادات، الأيقونات، مكتبة Firebase، الخطوط) بيتحمّل في الجهاز وقت التثبيت، وبيفتح من الجهاز فورًا من غير ما يستنى الشبكة.
   - الشبكة بتتستخدم في الخلفية بس: تحديث الملفات، فحص النسخة الجديدة (version.json)، المزامنة (Firestore ليها كاش خاص بيها).
   - النسخة الجديدة بتنزل وتستنى، وبتتفعل لما التطبيق يطلب (SKIP) أو يتقفل ويتفتح. */
const V='masroofy-1.6.4-d2fa2869ea';
const SHELL=['./','index.html','manifest.webmanifest','firebase-config.js','version.json','icons/icon-192.png','icons/icon-180.png','icons/icon-512.png','icons/maskable-512.png'];
const FB='https://www.gstatic.com/firebasejs/10.12.2/';
const CDN=[FB+'firebase-app-compat.js',FB+'firebase-auth-compat.js',FB+'firebase-firestore-compat.js'];
const FONT_CSS='https://fonts.googleapis.com/css2?family=IBM+Plex+Sans+Arabic:wght@400;500;600;700&family=Readex+Pro:wght@500;600;700&display=swap';
/* Cloudflare بيعمل redirect من index.html إلى /. رد فيه redirected=true ممنوع يتقدّم لطلب تنقّل (الصفحة بتفشل تفتح). بنعيد بناءه نظيف. */
const clean=async res=>{ if(!res||!res.redirected)return res; const b=await res.blob(); return new Response(b,{status:200,statusText:'OK',headers:res.headers}); };
const ROOT=()=>new URL('./',self.registration.scope).href;
const tmo=(p,ms)=>Promise.race([p,new Promise((_,j)=>setTimeout(()=>j(new Error('timeout')),ms))]);
async function precache(){
  const c=await caches.open(V);
  await Promise.allSettled(SHELL.map(u=>tmo(fetch(new Request(u,{cache:'reload'})).then(async r=>{ if(!r.ok)throw new Error(r.status); const x=await clean(r); await c.put(u==='./'?ROOT():u,x.clone()); if(u==='./')await c.put('index.html',x); }),20000)));
  await Promise.allSettled(CDN.map(u=>tmo(fetch(new Request(u,{mode:'no-cors'})).then(r=>c.put(u,r)),25000)));
  try{ const r=await tmo(fetch(FONT_CSS),15000); const css=await r.clone().text(); await c.put(FONT_CSS,r);
    const urls=[...new Set((css.match(/https:\/\/fonts\.gstatic\.com\/[^)'"\s]+/g)||[]))];
    await Promise.allSettled(urls.map(u=>tmo(fetch(u).then(x=>{ if(x.ok)return c.put(u,x); }),25000))); }catch(e){}
}
self.addEventListener('install',e=>{ e.waitUntil(precache()); });
self.addEventListener('message',e=>{ if(e.data&&e.data.type==='SKIP')self.skipWaiting(); });
self.addEventListener('activate',e=>{ e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k.startsWith('masroofy-')&&k!==V).map(k=>caches.delete(k)))).then(()=>self.clients.claim())); });
const EXT=/(^|\.)(gstatic\.com|fonts\.googleapis\.com)$/;
const FRESH=/\/(version\.json|firebase-config\.js)$/;     /* دول بنفضّل الجديد منهم بس مش بنستنى الشبكة أكتر من 3 ثواني */
const M={ignoreSearch:true,ignoreVary:true};
const keep=async(r,res)=>{ if(res&&(res.ok||res.type==='opaque')){ const x=await clean(res); const c=x.clone(); caches.open(V).then(k=>k.put(r,c)).catch(()=>{}); return x; } return res; };
self.addEventListener('fetch',e=>{
  const r=e.request; if(r.method!=='GET')return; const u=new URL(r.url);
  if(/firestore\.googleapis\.com|identitytoolkit|securetoken|firebaseinstallations|accounts\.google\.com|apis\.google\.com|\/sw\.js$/.test(u.href))return;
  const same=u.origin===location.origin;
  if(same&&FRESH.test(u.pathname)){
    e.respondWith(tmo(fetch(r,{cache:'no-store'}),3000).then(res=>keep(r,res)).catch(()=>caches.match(r,M).then(h=>h||Response.error())));
    return;
  }
  if(same||EXT.test(u.hostname)){
    const nav=same&&r.mode==='navigate';
    e.respondWith(caches.match(nav?ROOT():r,M).then(async hit=>{
      if(nav&&!hit)hit=await caches.match('index.html',M);
      /* من الجهاز فورًا، والتحديث بيتسحب في الخلفية للمرة الجاية */
      const net=fetch(nav?new Request(ROOT(),{cache:'no-store'}):r).then(res=>keep(nav?ROOT():r,res));
      if(hit){ e.waitUntil(net.catch(()=>{})); return hit; }
      /* مفيش نسخة محفوظة: الشبكة بس، لكن من غير ما نعلّق الصفحة (مكتبة خارجية ناقصة تفشل بسرعة) */
      return (same?net:tmo(net,4000)).catch(()=>nav?caches.match(ROOT(),M).then(h=>h||Response.error()):Response.error());
    }));
  }
});

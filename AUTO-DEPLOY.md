# النشر التلقائي: تعدّل في مكان واحد، والباقي لوحده

## الفكرة
مشروع واحد (`site/` + `native/` + `version.properties`) على GitHub. بتستبدل الملفات (Replace All زي SoutLab) وتعمل `git push`، وبعدها:
- **الموقع:** Cloudflare Pages بيشوف الـpush وينشر لوحده. الموقع بيحدّث نفسه عند المستخدم (آلية التحديث اللي فيه أصلًا) ← من غير رفع يدوي.
- **الأندرويد:** GitHub Actions بتشغّل الاختبارات وتبني APK موقّع وتعمل Release وتحدّث `android-latest.json` في الموقع. التطبيق بيفحصه وبيطلع لك بانر "في نسخة جديدة ← نزّل وثبّت" (بيتثبّت فوق القديم وبياناتك محفوظة).
- **Android Studio:** تفتح المجلد `native/` زي الأول وتشتغل عادي. مش لازم تنتظر Actions لو عايز تجرب بسرعة.

الموقع والتطبيق مش ملف واحد، لأن التطبيق Kotlin حقيقي مش متصفح. لكن هما بيتنشروا بنفس الـpush.

## إعداد مرة واحدة (حوالي 20 دقيقة)
1. اعمل مستودع GitHub (يفضّل Public عشان رابط الـAPK يفتح من الموبايل. لو Private قولي ونعمل توزيع تاني) وارفع محتوى المجلد ده.
2. **Cloudflare:** Workers & Pages ← Create ← Pages ← Connect to Git ← اختار المستودع. Build command: فاضي. Output directory: `site`. (انسخ `firebase-config.js` بتاعك الحقيقي في `site/` قبل الـpush.)
3. اكتب رابط موقعك في `version.properties` ← `siteUrl=https://...pages.dev` (من غيره فحص التحديث في التطبيق مقفول).
4. **أسرار GitHub:** Settings ← Secrets and variables ← Actions ← New secret:
   - `GOOGLE_SERVICES_JSON_B64`: `base64 -w0 app/google-services.json`
   - `KEYSTORE_B64`: `base64 -w0 signing.keystore`
   - `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`
   الكلمات دي اتبعتت في المحادثة قبل كده، فالأفضل تعمل upload key جديد وتفعّل Play App Signing قبل ما تعتمد عليها.
5. أول APK: ثبّته يدويًا مرة. بعد كده كل تحديث بيجيلك من جوه التطبيق.

## كل تحديث بعد كده
```
node tools/bump.js --site 1.7.0 --notes "الجديد;سطر تاني"   # لو غيّرت الموقع
node tools/bump.js --android 2.0.0-alpha5                    # لو غيّرت الأندرويد
git add -A && git commit -m "..." && git push
```
ده كل شيء. بعد دقايق الموقع يتحدّث والـAPK يجهز.
(لو عدّلت من غير bump الموقع بيتنشر بس، والأندرويد ما بيعملش Release جديد.)

## الـrules
`firestore.rules` لسه بتتنشر يدوي من Firebase Console لما تتغيّر (نادرًا). ما أتمتتهاش عشان غلطة فيها تقفل بياناتك.

## حالة الاختبار
- `bump.js` و`make-android-latest.js` والـYAML: اتجرّبوا محليًا.
- الـworkflows نفسها، وCloudflare Git، وبانر التحديث في التطبيق، وتثبيت APK فوق القديم: **لم تُجرَّب** (مفيش GitHub/Android هنا). أول تشغيل ممكن يحتاج تظبيط، ابعتلي اللوج.

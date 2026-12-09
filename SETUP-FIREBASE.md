# إعداد Firebase لمصروفي (مرة واحدة)

المشروع: `masroofy-404c0` (نفس مشروع الموقع). الباكدج: `dev.workers.mohamedmansour123123123.masroofy.twa`

## 1) إضافة تطبيق Android وتنزيل google-services.json
1. https://console.firebase.google.com ← مشروع masroofy-404c0 ← ⚙ Project settings ← تبويب General.
2. تحت Your apps اضغط **Add app** ← أيقونة Android.
3. Android package name: `dev.workers.mohamedmansour123123123.masroofy.twa` (بالظبط). Nickname: مصروفي. حط SHA-1 هنا لو معاك (الخطوة 2) أو أضفه بعدين.
4. **Download google-services.json** وتخطّى باقي خطوات المعالج (الـGradle متظبّط).
5. حطه في `native/app/google-services.json` للبناء المحلي. للبناء على GitHub: حوّله Base64 وحطه سر (الخطوة 6). **متحطوش في أي ZIP أو commit** (`.gitignore` بيتجاهله).

## 2) بصمات التوقيع SHA-1 و SHA-256
بدونها دخول جوجل بيفشل (غالبًا بخطأ 10 أو "no credentials available").
- **مفتاح الـrelease بتاعك:** `keytool -list -v -keystore signing.keystore -alias <ALIAS>` وانسخ SHA1 و SHA256.
- **مفتاح debug (لو بتبني من Android Studio):** `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`
- **Play App Signing (بعد الرفع على Google Play):** Play Console ← Setup ← App signing ← انسخ SHA-1/SHA-256 بتوع *App signing key* وضيفهم هنا كمان.
- في Firebase: Project settings ← Your apps ← تطبيق الأندرويد ← **Add fingerprint** لكل بصمة. بعد الإضافة **نزّل google-services.json تاني** (بيتحدّث فيه الـWeb client).

## 3) تفعيل طرق الدخول
Authentication ← Sign-in method:
- **Email/Password**: Enable (سيب Email link مقفول).
- **Google**: Enable ← اختار Support email ← Save.
- Settings ← User actions: خلي "One account per email address" شغّال (الافتراضي).
- Settings ← Authorized domains: لازم يكون فيها دومين الموقع (Cloudflare Pages).

## 4) نشر قواعد Firestore
Firestore Database ← Rules ← الصق محتوى `site/firestore.rules` ← **Publish**. (أو `firebase deploy --only firestore:rules`.) القواعد بتخلي كل مستخدم يقرأ ويكتب في `users/{uid}` بتاعه بس.
اختبار سريع: Rules Playground، قراءة `users/<uid-تاني>/docs/state` بمستخدم مختلف لازم ترفض.

## 5) فهرس/قاعدة البيانات
لو Firestore لسه ما اتعملتش: Create database ← Production mode ← اختار منطقة قريبة (مثلًا europe-west). مفيش indexes مخصصة مطلوبة.

## 6) أسرار GitHub (للبناء التلقائي)
Settings ← Secrets and variables ← Actions ← New repository secret:
| السر | القيمة |
|---|---|
| GOOGLE_SERVICES_JSON_B64 | `base64 -w0 google-services.json` |
| KEYSTORE_B64 | `base64 -w0 signing.keystore` |
| KEYSTORE_PASSWORD / KEY_PASSWORD / KEY_ALIAS | بيانات المفتاح |
الـworkflow بيفشل برسالة واضحة لو أسرار التوقيع ناقصة، وبيحذّر لو google-services ناقص.
**الـkeystore القديم اتبعت في شات = مكشوف**: اعمل upload key جديد وفعّل Play App Signing قبل النشر.

## 7) تجربة الربط (بحساب تجريبي أولًا)
1. الموقع: سجّل بحساب جوجل ← أضف حساب وحركة.
2. التطبيق (جهاز تاني): نفس حساب جوجل ← لازم تظهر نفس البيانات.
3. أضف مصروف من التطبيق ← يظهر في الموقع. عدّل حركة في الموقع ← تظهر في التطبيق.
4. اقطع النت، أضف حركات، رجّع النت ← تترفع. الرئيسية بتعرض آخر مزامنة وأي مشكلة.
5. اخرج وادخل بحساب تاني ← لازم ما تظهرش بيانات الأول؛ ارجع للأول ← بياناته ترجع.
6. حساب إيميل وكلمة سر: سجّل ← فعّل من الإيميل ← "فعّلت الإيميل". بعدها اربط جوجل من الحساب والمزامنة وتأكد إن نفس البيانات بتظهر.
سجّل النتايج PASS/FAIL؛ أنا ما اختبرتش أي حاجة من دول على Firebase حقيقي.

## أخطاء شائعة
- `PERMISSION_DENIED`: القواعد مش منشورة أو داخل بحساب غير صاحب البيانات.
- دخول جوجل بيفشل: SHA ناقص أو google-services.json قديم (نزّله تاني بعد إضافة SHA).
- "Firebase غير مفعّل في البناء": google-services.json مش في `native/app`.

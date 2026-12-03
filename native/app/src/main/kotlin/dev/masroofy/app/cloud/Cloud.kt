package dev.masroofy.app.cloud

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import dev.masroofy.core.BackupReader
import dev.masroofy.core.J
import dev.masroofy.core.ProfileSnapshot
import dev.masroofy.core.Snapshots
import kotlinx.coroutines.tasks.await

/**
 * الطبقة السحابية (اختيارية: التطبيق شغال كله بدونها). التهيئة بتتم من google-services.json (إعداد تطبيق Android المسجّل في Firebase) عبر Gradle plugin،
 * ومفيش إعدادات ويب مكتوبة يدويًا. لو الملف مش موجود → available() = false والواجهة بتشرح الخطوة الناقصة.
 */
object Cloud {
    fun available(ctx: Context): Boolean = runCatching { FirebaseApp.getApps(ctx).isNotEmpty() || FirebaseApp.initializeApp(ctx) != null }.getOrDefault(false)

    private fun fs(ctx: Context): FirebaseFirestore {
        check(available(ctx)) { "Firebase غير مفعّل في البناء ده: ضيف ملف google-services.json في مجلد app (راجع SETUP.md)." }
        val db = FirebaseFirestore.getInstance()
        // Room هي قاعدة البيانات الأساسية؛ كاش Firestore في الذاكرة بس (مفيش نسخة تانية على القرص)
        runCatching { db.firestoreSettings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder().setLocalCacheSettings(com.google.firebase.firestore.MemoryCacheSettings.newBuilder().build()).build() }
        return db
    }

    fun user(ctx: Context): FirebaseUser? = runCatching { if (available(ctx)) FirebaseAuth.getInstance().currentUser else null }.getOrNull()

    private fun webClientId(ctx: Context): String? =
        ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName).takeIf { it != 0 }?.let { ctx.getString(it) }

    suspend fun signInEmail(ctx: Context, email: String, pass: String, create: Boolean): Result<FirebaseUser> = runCatching {
        check(available(ctx)) { "Firebase غير مفعّل في البناء ده (google-services.json ناقص)." }
        val a = FirebaseAuth.getInstance()
        (if (create) a.createUserWithEmailAndPassword(email, pass) else a.signInWithEmailAndPassword(email, pass)).await().user ?: error("no user")
    }

    /** Credential Manager + Firebase Auth: نفس حساب جوجل المستخدم في الموقع ← نفس الـUID ← نفس البيانات. */
    suspend fun signInGoogle(act: Activity): Result<FirebaseUser> = runCatching {
        check(available(act)) { "Firebase غير مفعّل في البناء ده (google-services.json ناقص)." }
        val wid = webClientId(act) ?: error("ملف google-services.json لا يحتوي على Web client (فعّل Google في Authentication وسجّل SHA-1 ثم نزّل الملف تاني).")
        val req = GetCredentialRequest.Builder().addCredentialOption(GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false).setServerClientId(wid).build()).build()
        val c = CredentialManager.create(act).getCredential(act, req).credential
        require(c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "نوع بيانات اعتماد غير متوقع" }
        val tok = GoogleIdTokenCredential.createFrom(c.data).idToken
        FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(tok, null)).await().user ?: error("no user")
    }

    fun signOut(ctx: Context) { runCatching { if (available(ctx)) FirebaseAuth.getInstance().signOut() } }

    /** قراءة فقط لكل مستندات الحساب (كل الملفات الشخصية). لازم نت. مش بيكتب أي حاجة. */
    @Suppress("UNCHECKED_CAST")
    suspend fun fetchSnapshots(ctx: Context, uid: String): Result<List<ProfileSnapshot>> = runCatching {
        val snap = fs(ctx).collection("users").document(uid).collection("docs").get(Source.SERVER).await()
        Snapshots.fromDocs(snap.documents.associate { it.id to ((it.data ?: emptyMap<String, Any?>()) as J) })
    }

    /** النسخ الاحتياطية المشفّرة بتاعة الموقع (قراءة فقط). */
    suspend fun listBackups(ctx: Context, uid: String): Result<List<Map<String, Any?>>> = runCatching {
        fs(ctx).collection("users").document(uid).collection("backups").whereEqualTo("k", "m").get(Source.SERVER).await()
            .documents.mapNotNull { it.data }.filter { it["status"] == "complete" }.sortedByDescending { (it["at"] as? Number)?.toLong() ?: 0L }
    }

    /** يفتح نسخة مشفرة ويرجّع كل الملفات الشخصية (مش الرئيسي بس) بعد التحقق من الطول والبصمة SHA-256. */
    suspend fun openBackup(ctx: Context, uid: String, meta: Map<String, Any?>, password: String): Result<List<ProfileSnapshot>> = runCatching {
        val col = fs(ctx).collection("users").document(uid).collection("backups"); val id = meta["id"].toString()
        val parts = (0 until ((meta["chunks"] as Number).toInt())).map { n -> col.document("${id}_c$n").get(Source.SERVER).await().getString("d") ?: throw BackupReader.BackupException("جزء ناقص ($n)") }
        Snapshots.fromBackupJson(BackupReader.decryptJson(meta, parts, password))
    }

    /** يسمع تغييرات السحابة (من الموقع أو جهاز تاني) والتطبيق مفتوح، ويشغّل مزامنة فورية. */
    fun listen(ctx: Context, uid: String, onChange: () -> Unit): ListenerRegistration? = runCatching {
        fs(ctx).collection("users").document(uid).collection("docs").addSnapshotListener { s, e -> if (e == null && s != null && !s.metadata.isFromCache) onChange() }
    }.getOrNull()

    /** سجل الأجهزة المربوطة (بيظهر في الموقع). best-effort: لو القواعد لسه ما اتحدّثتش بيفشل بصمت. */
    suspend fun touchDevice(ctx: Context, uid: String, deviceId: String) { runCatching {
        fs(ctx).collection("users").document(uid).collection("devices").document(deviceId)
            .set(mapOf("name" to "${Build.MANUFACTURER} ${Build.MODEL}".take(60), "platform" to "android", "ver" to dev.masroofy.app.BuildConfig.VERSION_NAME, "t" to System.currentTimeMillis())).await() } }
}

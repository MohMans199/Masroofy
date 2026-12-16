package dev.masroofy.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * تنزيل وتثبيت تحديث التطبيق من جوه نفسه — والتنزيل **بيكمّل من مكانه**:
 *  - الملف بينزل في مجلد دائم (filesDir) مش الكاش، فلو التطبيق اتقفل أو الشاشة اتقفلت الملف بيفضل.
 *  - بنستخدم Range request فبيكمّل من آخر بايت وصل له بدل ما ينزّل من الأول.
 *  - لو التنزيل خلص، الملف بيفضل محفوظ ومحتاج بس زرار «تثبيت» من غير تنزيل تاني.
 * الأمان: الملف لازم يكون نفس التطبيق (نفس اسم الحزمة) ونفس رقم النسخة، والتوقيع بيتحقق منه أندرويد وقت التثبيت.
 */
object ApkUpdate {
    data class State(val phase: String = "idle", val pct: Int = 0, val done: Long = 0L, val total: Long = 0L,
                     val err: String = "", val file: File? = null)

    private const val PREF = "masroofy_update"
    private const val K_CODE = "code"
    private const val K_URL = "url"
    private const val K_TOTAL = "total"

    /** سكوب خاص بالتنزيل: بيفضل شغال لو المستخدم خرج من شاشة التحديث (طول ما العملية عايشة). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun dir(ctx: Context): File = File(ctx.filesDir, "updates").apply { mkdirs() }
    fun finalFile(ctx: Context): File = File(dir(ctx), "masroofy-update.apk")
    fun partFile(ctx: Context): File = File(dir(ctx), "masroofy-update.apk.part")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** هل النظام بيسمح للتطبيق ده يثبّت APK؟ (سماح «مصادر غير معروفة» للتطبيق نفسه) */
    fun canInstall(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.packageManager.canRequestPackageInstalls() else true

    /** شاشة السماح بالتثبيت من مصادر غير معروفة لهذا التطبيق. */
    fun openInstallPermission(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun codeOf(ctx: Context, f: File): Int? {
        val i = ctx.packageManager.getPackageArchiveInfo(f.absolutePath, 0) ?: return null
        if (i.packageName != ctx.packageName) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) i.longVersionCode.toInt() else i.versionCode
    }

    /** حالة التنزيل الحالية من على القرص: جاهز للتثبيت، أو نصّه نازل ونقدر نكمّل. */
    fun snapshot(ctx: Context, expectCode: Int): State {
        val done = finalFile(ctx)
        if (done.exists() && codeOf(ctx, done) == expectCode) return State("ready", 100, done.length(), done.length(), "", done)
        val part = partFile(ctx)
        val p = prefs(ctx)
        if (part.exists() && p.getInt(K_CODE, -1) == expectCode) {
            val total = p.getLong(K_TOTAL, 0L); val got = part.length()
            val pct = if (total > 0) ((got * 100) / total).toInt().coerceIn(0, 99) else 0
            return State("idle", pct, got, total, "", null)
        }
        return State()
    }

    /** يبدأ أو يكمّل التنزيل. آمن لو اتنادى أكتر من مرة. */
    fun start(ctx: Context, url: String, expectCode: Int) {
        if (_state.value.phase == "downloading") return
        val app = ctx.applicationContext
        _state.value = State("downloading", snapshot(app, expectCode).pct, snapshot(app, expectCode).done, snapshot(app, expectCode).total)
        scope.launch {
            runCatching { download(app, url, expectCode) }
                .onSuccess { f -> _state.value = State("ready", 100, f.length(), f.length(), "", f) }
                .onFailure { e -> _state.value = State("error", 0, partFile(app).length(), prefs(app).getLong(K_TOTAL, 0L), e.message ?: "التنزيل فشل", null) }
        }
    }

    /** يفتح مثبّت أندرويد على الملف اللي نزّلناه (أو بيكمّل من الحالة). */
    fun install(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".updates", file)
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)
    }

    /** عنوان الملف النهائي بعد متابعة تحويلات GitHub (الـRange بيتحط على العنوان النهائي). */
    private fun resolve(url: String): String {
        var u = url
        var hops = 0
        while (hops++ < 5) {
            val c = (URL(u).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 20000; useCaches = false; instanceFollowRedirects = false
                requestMethod = "GET"; setRequestProperty("Range", "bytes=0-0")
            }
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    if (loc.isNullOrBlank()) throw IllegalStateException("تحويل بدون عنوان")
                    u = if (loc.startsWith("http")) loc else URL(URL(u), loc).toString()
                    continue
                }
                return u
            } finally { c.disconnect() }
        }
        throw IllegalStateException("تحويلات كتير")
    }

    /** بينزّل الملف (أو بيكمّل من آخر بايت) ويرجّع الملف النهائي بعد التحقق. */
    private fun download(ctx: Context, url: String, expectCode: Int): File {
        val part = partFile(ctx); val done = finalFile(ctx); val p = prefs(ctx)
        if (done.exists()) {
            if (codeOf(ctx, done) == expectCode) return done
            done.delete()
        }
        if (part.exists() && p.getInt(K_CODE, -1) != expectCode) { part.delete(); p.edit().clear().apply() }
        p.edit().putInt(K_CODE, expectCode).putString(K_URL, url).apply()

        val finalUrl = resolve(url)
        var have = if (part.exists()) part.length() else 0L
        var total = p.getLong(K_TOTAL, 0L)
        var attempt = 0
        while (attempt++ < 3) {
            val c = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 30000; useCaches = false; instanceFollowRedirects = true
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
            }
            try {
                val code = c.responseCode
                if (code == 416) { // الملف الجزئي بقى أكبر من الأصل — نبدأ من الأول
                    part.delete(); have = 0; continue
                }
                if (code !in 200..299) throw IllegalStateException("السيرفر رد $code")
                if (code == 200 && have > 0) { part.delete(); have = 0 }   // السيرفر تجاهل الـRange
                if (code == 206) {
                    val cr = c.getHeaderField("Content-Range")            // bytes 100-999/1000
                    val t = cr?.substringAfterLast('/')?.toLongOrNull()
                    if (t != null && t > 0) total = t
                } else {
                    total = c.contentLengthLong
                }
                p.edit().putLong(K_TOTAL, total).apply()
                RandomAccessFile(part, "rw").use { raf ->
                    raf.seek(have)
                    c.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024); var lastPct = -1
                        while (true) {
                            val n = input.read(buf); if (n <= 0) break
                            raf.write(buf, 0, n); have += n
                            val pct = if (total > 0) ((have * 100) / total).toInt().coerceIn(0, 100) else 0
                            if (pct != lastPct) {
                                lastPct = pct
                                _state.value = State("downloading", pct, have, total, "", null)
                            }
                        }
                    }
                }
                if (total > 0 && have < total) throw IllegalStateException("التنزيل اتقطع عند $have من $total")
                break
            } finally { c.disconnect() }
        }
        if (part.length() <= 0L) throw IllegalStateException("الملف نزل فاضي")
        val got = codeOf(ctx, part) ?: throw IllegalStateException("الملف مش APK صالح")
        if (got != expectCode) throw IllegalStateException("رقم النسخة في الملف ($got) مش زي المتوقع ($expectCode)")
        if (done.exists()) done.delete()
        if (!part.renameTo(done)) throw IllegalStateException("مقدرتش أحفظ الملف")
        p.edit().putLong(K_TOTAL, done.length()).apply()
        return done
    }
}

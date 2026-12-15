package dev.masroofy.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * تنزيل وتثبيت تحديث التطبيق من جوه نفسه: من غير ما حد يفتح لينك أو يختار ملف.
 * الأمان: الملف لازم يكون نفس التطبيق (نفس الاسم) ونفس رقم النسخة اللي إحنا مستنيينه،
 * والتوقيع بيتحقق منه أندرويد نفسه وقت التثبيت (لازم نفس مفتاح التوقيع).
 */
object ApkUpdate {
    private const val NAME = "masroofy-update.apk"

    /** مكان الـAPK اللي بننزّله (كاش داخلي، بيتقرا من FileProvider). */
    fun file(ctx: Context): File = File(File(ctx.cacheDir, "updates").apply { mkdirs() }, NAME)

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

    /** ينزّل الـAPK ويرجّع الملف بعد التحقق إنه نفس التطبيق ونفس رقم النسخة. */
    suspend fun download(ctx: Context, url: String, expectCode: Int, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val out = file(ctx)
        if (out.exists()) out.delete()
        var conn: HttpURLConnection? = null
        try {
            var u = url
            var hops = 0
            while (hops++ < 5) {
                val c = (URL(u).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 30000; useCaches = false; instanceFollowRedirects = false
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) throw IllegalStateException("تحويل بدون عنوان")
                    u = if (loc.startsWith("http")) loc else URL(URL(u), loc).toString()
                    continue
                }
                if (code !in 200..299) { c.disconnect(); throw IllegalStateException("السيرفر رد $code") }
                conn = c
                break
            }
            val c = conn ?: throw IllegalStateException("مش عارف أوصل للسيرفر")
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                    while (true) {
                        val n = input.read(buf); if (n <= 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) {
                            val p = (done * 100 / total).toInt()
                            if (p != last) { last = p; onProgress(p) }
                        }
                    }
                }
            }
        } finally { conn?.disconnect() }
        if (out.length() <= 0L) throw IllegalStateException("الملف نزل فاضي")
        val info = ctx.packageManager.getPackageArchiveInfo(out.absolutePath, 0)
            ?: throw IllegalStateException("الملف مش APK صالح")
        if (info.packageName != ctx.packageName) throw IllegalStateException("الملف مش بتاع مصروفي")
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt() else info.versionCode
        if (code != expectCode) throw IllegalStateException("رقم النسخة في الملف ($code) مش زي المتوقع ($expectCode)")
        out
    }

    /** يفتح مثبّت أندرويد على الملف اللي نزّلناه. */
    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".updates", apk)
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)
    }
}

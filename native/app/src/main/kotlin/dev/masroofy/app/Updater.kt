package dev.masroofy.app

import dev.masroofy.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * فحص تحديث التطبيق: بيقرا android-latest.json من **جيت هاب** الأول (المصدر الأساسي: كل إصدار بيتكتب في المستودع)،
 * والموقع خط تاني للاحتياط. مفيش تثبيت صامت: بتفتح الرابط وتضغط تثبيت.
 */
object Updater {
    data class Info(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

    /** ملف الإصدار في المستودع — بيتحدّث تلقائيًا من الـCI مع كل بناء. */
    private const val GH_URL = "https://raw.githubusercontent.com/MohMans199/Masroofy/main/site/android-latest.json"

    /** الترتيب مهم: جيت هاب الأول، وبعده موقع التطبيق (لو متظبط في version.properties). */
    private val sources: List<String> get() = listOf(GH_URL, BuildConfig.UPDATE_URL).filter { it.startsWith("https://") }
    val enabled get() = sources.isNotEmpty()

    /** null = مفيش تحديث أو تعذر الفحص (الفحص best-effort ومش بيعطّل التطبيق أبدًا). */
    suspend fun check(): Result<Info?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!enabled) return@runCatching null
            var best: Info? = null
            for (u in sources) {
                val i = runCatching { fetch(u) }.getOrNull() ?: continue
                val cur = best
                if (i.versionCode > BuildConfig.VERSION_CODE && i.apkUrl.startsWith("https://") && (cur == null || i.versionCode > cur.versionCode)) best = i
            }
            best
        }
    }

    private fun fetch(url: String): Info {
        val sep = if (url.contains('?')) '&' else '?'
        val c = (URL(url + sep + "t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000; useCaches = false }
        try {
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            return Info(j.getInt("versionCode"), j.optString("versionName"), j.getString("apkUrl"), j.optString("notes"))
        } finally { c.disconnect() }
    }
}

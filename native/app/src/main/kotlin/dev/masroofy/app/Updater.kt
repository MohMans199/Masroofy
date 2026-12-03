package dev.masroofy.app

import dev.masroofy.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** فحص تحديث التطبيق: بيقرا android-latest.json من موقعك (بيتولّد تلقائيًا مع كل بناء). مفيش تثبيت صامت: بتفتح الرابط وتضغط تثبيت. */
object Updater {
    data class Info(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)
    val enabled get() = BuildConfig.UPDATE_URL.startsWith("https://")

    /** null = مفيش تحديث أو تعذر الفحص (الفحص best-effort ومش بيعطّل التطبيق أبدًا). */
    suspend fun check(): Result<Info?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!enabled) return@runCatching null
            val c = (URL(BuildConfig.UPDATE_URL + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000; useCaches = false }
            try {
                val j = JSONObject(c.inputStream.bufferedReader().readText())
                val i = Info(j.getInt("versionCode"), j.optString("versionName"), j.getString("apkUrl"), j.optString("notes"))
                if (i.versionCode > BuildConfig.VERSION_CODE && i.apkUrl.startsWith("https://")) i else null
            } finally { c.disconnect() }
        }
    }
}

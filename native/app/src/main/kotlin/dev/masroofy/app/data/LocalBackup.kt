package dev.masroofy.app.data

import android.content.Context
import dev.masroofy.app.MasroofyApp
import dev.masroofy.core.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/** نسخة احتياطية محلية بصيغة JSON اللي الموقع بيصدّرها/يستوردها (كل الملفات الشخصية). بتتعمل قبل أي استيراد أو ربط، وتتحفظ في مجلد التطبيق الخاص. */
object LocalBackup {
    fun build(app: MasroofyApp): String {
        val local = app.local(); val (profiles, _) = local.profiles(); val data = LinkedHashMap<String, Any?>()
        for (p in profiles) { val pid = p["id"].toString(); val st = LinkedHashMap(local.state(pid)); val tomb = st.remove("tomb")
            val txs = local.monthKeys(pid).sorted().flatMap { local.monthTxs(pid, it) }
            data[pid] = LinkedHashMap(st).also { it["txs"] = txs; it["tomb"] = tomb } }
        return WebSync.stringify(linkedMapOf("app" to "masroofy", "v" to 3, "at" to System.currentTimeMillis(), "profiles" to profiles.map { linkedMapOf("id" to it["id"], "name" to it["name"]) }, "data" to data))
    }

    /** لقطة ملف شخصي من القاعدة المحلية (للمعاينة والمقارنة بعد الاستيراد). */
    fun snapshot(app: MasroofyApp, pid: String): ProfileSnapshot {
        val local = app.local(); val name = local.profiles().first.firstOrNull { it["id"] == pid }?.get("name")?.toString() ?: pid
        return ProfileSnapshot(pid, name, local.state(pid), local.monthKeys(pid).sorted().flatMap { local.monthTxs(pid, it) })
    }

    fun write(app: MasroofyApp, tag: String): File {
        val dir = File(app.filesDir, "backups").apply { mkdirs() }
        val f = File(dir, "masroofy-$tag-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".json")
        f.writeText(build(app)); return f
    }

    fun list(ctx: Context): List<File> = File(ctx.filesDir, "backups").listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
}

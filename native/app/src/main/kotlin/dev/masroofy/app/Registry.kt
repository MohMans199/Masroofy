package dev.masroofy.app

import android.content.Context
import dev.masroofy.core.J
import dev.masroofy.core.MiniJson
import dev.masroofy.core.WebSync
import java.util.UUID

/**
 * سجل الجهاز: مين مالك البيانات (owner = "local" قبل الربط، أو Firebase UID بعد الربط)، قوائم الملفات الشخصية لكل مالك، حالة المزامنة.
 * كل (مالك، ملف شخصي) ليه قاعدة Room لوحده، فمستخدمين مختلفين على نفس الجهاز مش بيتخلطوا.
 */
class Registry(ctx: Context) {
    private val p = ctx.getSharedPreferences("masroofy_registry", Context.MODE_PRIVATE)
    private val boot = ctx.getSharedPreferences("masroofy_boot", Context.MODE_PRIVATE)   // متوافق مع alpha: "profile" = اسم قاعدة المحلي القديمة

    var owner: String get() = p.getString("owner", "local") ?: "local"; set(v) { p.edit().putString("owner", v).apply() }
    val legacyProfile: String? get() = boot.getString("profile", null)
    var activePid: String get() = p.getString("activePid", "main") ?: "main"; set(v) { p.edit().putString("activePid", v).apply() }
    var syncEnabled: Boolean get() = p.getBoolean("syncEnabled", true); set(v) { p.edit().putBoolean("syncEnabled", v).apply() }
    val deviceId: String get() = boot.getString("device", null) ?: ("d" + UUID.randomUUID().toString().replace("-", "").take(12)).also { boot.edit().putString("device", it).apply() }

    fun lastPull(owner: String) = p.getLong("lastPull_$owner", 0L)
    fun setLastPull(owner: String, v: Long) { p.edit().putLong("lastPull_$owner", v).apply() }

    @Suppress("UNCHECKED_CAST") fun profiles(owner: String): Pair<List<J>, Set<String>> {
        val l = p.getString("profiles_$owner", null)?.let { runCatching { MiniJson.parse(it) as List<Map<String, Any?>> }.getOrNull() }
            ?: listOf(linkedMapOf("id" to "main", "name" to "حسابي", "pin" to null, "plen" to 0))
        val g = p.getString("gone_$owner", null)?.let { runCatching { (MiniJson.parse(it) as List<Any?>).map { x -> x.toString() }.toSet() }.getOrNull() } ?: emptySet()
        return l to g
    }
    fun setProfiles(owner: String, list: List<J>, gone: Set<String>) { p.edit().putString("profiles_$owner", WebSync.stringify(list)).putString("gone_$owner", WebSync.stringify(gone.toList())).apply() }
    fun copyProfiles(from: String, to: String) { val (l, g) = profiles(from); setProfiles(to, l, g) }

    // حالة المزامنة للعرض
    var lastOk: Long get() = p.getLong("lastOk", 0L); set(v) { p.edit().putLong("lastOk", v).apply() }
    var lastError: String get() = p.getString("lastError", "") ?: ""; set(v) { p.edit().putString("lastError", v).apply() }
    var lastConflicts: Int get() = p.getInt("lastConflicts", 0); set(v) { p.edit().putInt("lastConflicts", v).apply() }
}

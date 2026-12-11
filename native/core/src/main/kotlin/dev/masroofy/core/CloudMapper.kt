package dev.masroofy.core

/**
 * يقرأ مستندات Firestore بتاعة نسخة الويب 1.6.1 (مجموعة users/{uid}/docs) ويحوّلها لنماذج النواة. للقراءة فقط.
 * المستندات: state (الحسابات/الديون/الأمانات/التصنيفات/...)، m-YYYY-MM[-pN] (الحركات)، profiles.
 * الحساب الرئيسي بدون بادئة؛ باقي الملفات الشخصية بادئتها p_<id>-.
 */
object CloudMapper {
    data class Imported(
        val accounts: List<Account>, val txs: List<Tx>, val debts: List<Debt>, val trusts: List<Trust>,
        val catsOut: List<String>, val catsIn: List<String>, val tomb: Set<String>,
        val rawState: Map<String, Any?>, val profileNames: List<String>, val skippedTxs: Int
    )

    private fun num(x: Any?): Double? = (x as? Number)?.toDouble() ?: (x as? String)?.toDoubleOrNull()
    private fun str(x: Any?): String = x?.toString() ?: ""
    @Suppress("UNCHECKED_CAST") private fun list(x: Any?): List<Map<String, Any?>> = (x as? List<*>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()
    @Suppress("UNCHECKED_CAST") private fun map(x: Any?): Map<String, Any?> = (x as? Map<String, Any?>) ?: emptyMap()

    /** بيانات ملف شخصي واحد من نسخة احتياطية (نفس مفاتيح state + txs في مصفوفة واحدة). */
    fun fromProfileData(d: Map<String, Any?>): Imported = parse(mapOf("state" to d, "m-all" to mapOf("txs" to d["txs"])))

    fun parse(docs: Map<String, Map<String, Any?>>, profile: String = "main"): Imported {
        val p = if (profile == "main") "" else "p_$profile-"
        val st = docs[p + "state"] ?: emptyMap()
        val tomb = ((st["tomb"] as? List<*>)?.map { it.toString() } ?: emptyList()).toSet()
        val accounts = list(st["accounts"]).mapIndexed { i, a ->
            val type = AccountType.of(when (val t = str(a["type"])) { "usd" -> "fx"; "saving", "held" -> "other"; else -> t })
            val unit = str(a["unit"]).ifBlank { if (str(a["type"]) == "usd") "USD" else type.unit }
            Account(str(a["id"]), str(a["name"]), type, num(a["open"]) ?: 0.0, unit, (num(a["karat"]) ?: 21.0).toInt(),
                archived = a["arch"] == true, pinned = a["pin"] == true, ord = (num(a["ord"]) ?: i.toDouble()).toInt())
        }.filter { it.id.isNotEmpty() }
        val monthKeys = docs.keys.filter { it.startsWith(p + "m-") }.sorted()
        var skipped = 0
        val txs = monthKeys.flatMap { k -> list(docs[k]!!["txs"]) }.mapNotNull { t ->
            val type = TxType.of(str(t["t"])) ?: TxType.UNKNOWN; val id = str(t["id"]); val amt = num(t["amt"])
            if (id.isEmpty() || amt == null || id in tomb) { if (id !in tomb) skipped++; null }
            else Tx(id, type, str(t["ts"]), str(t["acc"]), str(t["to"]), str(t["from"]), amt, num(t["amt2"]),
                num(t["sg"])?.toInt(), str(t["kind"]), str(t["ref"]), str(t["cat"]), str(t["note"]), str(t["reason"]), num(t["egp"]) ?: 0.0, false, (num(t["u"]) ?: 0.0).toLong())
        }.distinctBy { it.id }
        val debts = list(st["debts"]).map { Debt(str(it["id"]), str(it["who"]), if (str(it["dir"]) == "forMe") DebtDir.FOR_ME else DebtDir.ON_ME, num(it["principal"]) ?: 0.0, str(it["due"])) }
        val trusts = list(st["trusts"]).map { Trust(str(it["id"]), str(it["name"])) }
        val cats = map(st["cats"])
        fun names(x: Any?) = (x as? List<*>)?.map { it.toString() } ?: emptyList()
        val profs = list(docs["profiles"]?.get("list")).map { str(it["name"]) }
        return Imported(accounts, txs, debts, trusts, names(cats["out"]), names(cats["in"]), tomb, st, profs, skipped)
    }
}

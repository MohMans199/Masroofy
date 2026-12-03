package dev.masroofy.core

/**
 * لقطة كاملة لملف شخصي بدون أي فقد: كل مفاتيح state (accounts, trusts, debts, jams, goals, bills, invs, cats, rates, budgets, tomb)
 * + كل الحركات بصيغتها الأصلية (J) بما فيها الحقول غير المعروفة. مصدرها: Firestore (كل الملفات الشخصية) أو نسخة سحابية مشفرة أو ملف JSON من الموقع.
 * الاستيراد في Room بيتم من هنا، والمعاينة بتتحسب من نفس اللقطة قبل أي كتابة.
 */
data class ProfileSnapshot(val id: String, val name: String, val state: J, val txs: List<J>) {
    val tomb: Set<String> get() = (state["tomb"] as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()
}

object Snapshots {
    private val docRe = Regex("^(?:p_([A-Za-z0-9]+)-)?(state|m-\\d{4}-\\d{2}(?:-p\\d{1,2})?)$")
    @Suppress("UNCHECKED_CAST") private fun lm(x: Any?): List<J> = ((x as? List<Any?>) ?: emptyList()).mapNotNull { it as? Map<String, Any?> }

    private fun build(id: String, name: String, st: J?, rawTxs: List<J>): ProfileSnapshot {
        val state = WebSync.stateDocOf(st ?: emptyMap())
        val tomb = (state["tomb"] as List<*>).map { it.toString() }.toSet()
        val best = LinkedHashMap<Any?, J>()
        for (t in rawTxs) { val i = t["id"] ?: continue; if (i.toString() in tomb) continue
            val cur = best[i]; if (cur == null || WebSync.num(t["u"]) > WebSync.num(cur["u"])) best[i] = t }
        return ProfileSnapshot(id, name, state, best.values.toList())
    }

    /** كل الملفات الشخصية من مستندات users/{uid}/docs (مفتاح الـMap = docId). قراءة فقط. */
    fun fromDocs(docs: Map<String, J>): List<ProfileSnapshot> {
        val plist = lm(docs["profiles"]?.get("list")).ifEmpty { listOf(mapOf("id" to "main", "name" to "حسابي")) }
        val names = LinkedHashMap<String, String>(); plist.forEach { names[it["id"].toString()] = it["name"]?.toString() ?: it["id"].toString() }
        if ("main" !in names) names["main"] = "حسابي"
        docs.keys.mapNotNull { docRe.matchEntire(it)?.groupValues?.get(1) }.filter { it.isNotEmpty() && it !in names }.forEach { names[it] = it }   // ملف له بيانات من غير قيد في القائمة
        return names.map { (pid, name) ->
            val p = if (pid == "main") "" else "p_$pid-"
            val months = docs.keys.filter { k -> k.startsWith(p + "m-") && docRe.matchEntire(k)?.groupValues?.get(1).orEmpty() == (if (pid == "main") "" else pid) }.sorted()
            build(pid, name, docs[p + "state"], months.flatMap { lm(docs[it]?.get("txs")) })
        }
    }

    /** ملف JSON اللي بيصدّره الموقع {app:'masroofy', v, at, profiles:[{id,name}], data:{pid:{...state, txs}}}. */
    @Suppress("UNCHECKED_CAST") fun fromBackupJson(json: String): List<ProfileSnapshot> {
        val root = MiniJson.parse(json) as? Map<String, Any?> ?: throw BackupReader.BackupException("ملف النسخة مش بالصيغة المتوقعة")
        if (root["app"] != "masroofy") throw BackupReader.BackupException("ده مش ملف نسخة مصروفي")
        val data = root["data"] as? Map<String, Any?> ?: throw BackupReader.BackupException("الملف مفيهوش بيانات")
        val names = lm(root["profiles"]).associate { it["id"].toString() to (it["name"]?.toString() ?: it["id"].toString()) }
        return data.entries.mapNotNull { (pid, d) -> (d as? Map<String, Any?>)?.let { build(pid, names[pid] ?: pid, it, lm(it["txs"])) } }
    }

    fun toImported(s: ProfileSnapshot): CloudMapper.Imported = CloudMapper.parse(mapOf("state" to s.state, "m-all" to mapOf("txs" to s.txs)))

    data class AccBal(val id: String, val name: String, val unit: String, val balance: Double, val valueEgp: Double)
    data class Preview(val id: String, val name: String, val accounts: List<AccBal>, val counts: Map<String, Int>, val txCount: Int, val deletedTxs: Int,
                       val skippedTxs: Int, val netWorth: Double, val unpriced: List<String>)

    fun preview(s: ProfileSnapshot): Preview {
        val im = toImported(s); val rates = Rates.fromState(s.state["rates"] as? Map<String, Any?>)
        val l = Ledger(im.accounts, im.txs, im.debts, im.trusts, rates)
        val accs = im.accounts.map { AccBal(it.id, it.name, it.unit, l.balance(it), l.valueEgp(it)) }
        val unpriced = im.accounts.filter { it.unit != "EGP" && rates.rateOf(it) == 0.0 && l.balance(it) != 0.0 }.map { it.name }
        val counts = linkedMapOf<String, Int>(); WebSync.ARR_KEYS.forEach { counts[it] = (s.state[it] as? List<*>)?.size ?: 0 }
        counts["budgets"] = (s.state["budgets"] as? Map<*, *>)?.size ?: 0; counts["tomb"] = s.tomb.size
        return Preview(s.id, s.name, accs, counts, s.txs.size, s.tomb.size, im.skippedTxs, l.netWorth(), unpriced)
    }

    /** مقارنة معاينتين (مثلًا لقطة السحابة مقابل بعد الاستيراد المحلي): بترجع الفروق بس، فاضية = متطابق. */
    fun diff(a: Preview, b: Preview): List<String> {
        val out = ArrayList<String>()
        if (a.txCount != b.txCount) out += "عدد الحركات ${a.txCount} ≠ ${b.txCount}"
        a.counts.forEach { (k, v) -> if (b.counts[k] != v) out += "$k: $v ≠ ${b.counts[k]}" }
        val bm = b.accounts.associateBy { it.id }
        a.accounts.forEach { x -> val y = bm[x.id]; if (y == null) out += "حساب ناقص: ${x.name}" else if (kotlin.math.abs(x.balance - y.balance) > 0.0005) out += "رصيد ${x.name}: ${x.balance} ≠ ${y.balance}" }
        return out
    }
}

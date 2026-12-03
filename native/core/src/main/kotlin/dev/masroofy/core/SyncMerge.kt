package dev.masroofy.core

/**
 * دمج الحركات بين الجهاز والسحابة (منطق صرف، قابل للاختبار بدون Android ولا Firebase).
 * القواعد: الاتحاد بالـid؛ الأحدث (u) يكسب؛ المحذوف ما بيتبعتش حي من جهاز قديم (الحذف يكسب إلا لو التعديل أحدث، وساعتها بيتسجل تعارض)؛
 * أي id في tomb السحابة = محذوف نهائيًا. الدمج idempotent: إعادته على نفس المدخلات بيدّي نفس النتيجة.
 */
object SyncMerge {
    data class Result(val merged: List<Tx>, val toPush: List<Tx>, val toPull: List<Tx>, val conflicts: List<String>, val newTombs: Set<String>)

    private fun same(a: Tx, b: Tx) = a.copy(u = 0) == b.copy(u = 0) && a.u == b.u

    fun merge(local: List<Tx>, remote: List<Tx>, remoteTomb: Set<String> = emptySet()): Result {
        val l = local.associateBy { it.id }; val r = remote.associateBy { it.id }
        val merged = ArrayList<Tx>(); val push = ArrayList<Tx>(); val pull = ArrayList<Tx>(); val conf = ArrayList<String>(); val tombs = HashSet<String>()
        for (id in (l.keys + r.keys + remoteTomb).toSortedSet()) {
            val a = l[id]; val b = r[id]
            if (id in remoteTomb) { val t = (a ?: b!!).copy(deleted = true); merged += t; if (a != null && !a.deleted) pull += t; continue }
            when {
                a != null && b == null -> { merged += a; push += a; if (a.deleted) tombs += id }
                a == null && b != null -> { merged += b; pull += b }
                a != null && b != null -> {
                    if (same(a, b)) { merged += a; continue }
                    val win: Tx = when {
                        a.deleted != b.deleted -> {
                            val del = if (a.deleted) a else b; val live = if (a.deleted) b else a
                            if (live.u > del.u) { conf += id; live } else del
                        }
                        a.u >= b.u -> a
                        else -> b
                    }
                    merged += win
                    if (!same(win, b)) push += win
                    if (!same(win, a)) pull += win
                    if (win.deleted) tombs += id
                }
            }
        }
        return Result(merged, push, pull, conf, tombs)
    }
}

/** بناء مستندات الحركات الشهرية بنفس صيغة الويب (m-YYYY-MM و m-YYYY-MM-pN) عشان نسخة الموقع تقراها. */
object CloudWriter {
    fun txMap(t: Tx): Map<String, Any?> = linkedMapOf(
        "id" to t.id, "t" to t.type.key, "ts" to t.ts, "acc" to t.acc, "to" to t.to, "from" to t.from, "amt" to t.amt,
        "amt2" to t.amt2, "sg" to t.sg, "kind" to t.kind, "ref" to t.ref, "cat" to t.cat, "note" to t.note, "reason" to t.reason,
        "egp" to t.egp, "u" to t.u)

    fun monthDocs(txs: List<Tx>, perDoc: Int = 300): Map<String, Map<String, Any?>> {
        val out = linkedMapOf<String, Map<String, Any?>>()
        txs.filter { !it.deleted && it.ts.length >= 7 }.groupBy { "m-" + it.ts.substring(0, 7) }.toSortedMap().forEach { (k, list) ->
            list.sortedWith(compareBy({ it.ts }, { it.id })).chunked(perDoc).forEachIndexed { i, part ->
                out[if (i == 0) k else "$k-p${i + 1}"] = mapOf("txs" to part.map(::txMap))
            }
        }
        return out
    }
}

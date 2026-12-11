package dev.masroofy.core

/**
 * تحويل الحركة لصيغة الموقع (JSON) وبالعكس، مع ختم التعديل u وسلسلة h زي touchTx في الموقع.
 * الحقول الفاضية بتتشال (الموقع بيفترضها)، والحقول غير المعروفة بتتحفظ عند التعديل (patch على الـJSON الأصلي).
 */
object TxJson {
    fun toJ(t: Tx): MutableMap<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        m["id"] = t.id; m["t"] = t.type.key; m["ts"] = t.ts
        if (t.acc.isNotEmpty()) m["acc"] = t.acc; if (t.to.isNotEmpty()) m["to"] = t.to; if (t.from.isNotEmpty()) m["from"] = t.from
        m["amt"] = t.amt; if (t.amt2 != null) m["amt2"] = t.amt2
        m["sg"] = t.sign
        if (t.kind.isNotEmpty()) m["kind"] = t.kind; if (t.ref.isNotEmpty()) m["ref"] = t.ref; if (t.cat.isNotEmpty()) m["cat"] = t.cat
        m["note"] = t.note; if (t.reason.isNotEmpty()) m["reason"] = t.reason; m["egp"] = t.egp
        return m
    }

    /** web touchTx: u = max(now, prev.u+1)، و h = آخر 8 من (h السابق + u السابق). */
    fun touch(j: MutableMap<String, Any?>, prev: J?, now: Long): MutableMap<String, Any?> {
        val pu = WebSync.num(prev?.get("u")).toLong()
        val h = ArrayList<Any?>((prev?.get("h") as? List<*>) ?: emptyList<Any?>()); if (pu != 0L) h += pu
        j["h"] = h.takeLast(8); j["u"] = maxOf(now, pu + 1)
        return j
    }

    /** تعديل حركة موجودة: نحدّث الحقول المعروفة فقط ونسيب أي حقول تانية (من الموقع) زي ما هي، وبعدين touch. */
    fun patch(prev: J, t: Tx, now: Long): MutableMap<String, Any?> {
        val m = LinkedHashMap(prev); val n = toJ(t)
        listOf("acc", "to", "from", "amt2", "kind", "ref", "cat", "reason").forEach { k -> if (k !in n) m.remove(k) }
        m.putAll(n); return touch(m, prev, now)
    }

    fun fromJ(j: J): Tx? {
        val type = TxType.of(j["t"]?.toString()) ?: TxType.UNKNOWN; val id = j["id"]?.toString() ?: return null
        val amt = (j["amt"] as? Number)?.toDouble() ?: return null
        fun s(k: String) = j[k]?.toString() ?: ""
        return Tx(id, type, s("ts"), s("acc"), s("to"), s("from"), amt, (j["amt2"] as? Number)?.toDouble(), (j["sg"] as? Number)?.toInt(),
            s("kind"), s("ref"), s("cat"), s("note"), s("reason"), (j["egp"] as? Number)?.toDouble() ?: 0.0, false, WebSync.num(j["u"]).toLong())
    }
}

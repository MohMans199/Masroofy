package dev.masroofy.core

/**
 * أسعار الوحدات مقابل الجنيه. نفس منطق unitRate في الموقع: EGP=1، الذهب بالعيار (سعر العيار مباشرة أو مشتق من 24/21/18)، العملات بمفتاحها.
 * مفيش سعر = 0 (مش 1): الحساب الأجنبي من غير سعر مش بيتحسب جنيه بالغلط، والواجهة بتعرض "حدّد السعر".
 * ts = وقت آخر تحديث، src = المصدر. kind: اختيار نوع السعر (رسمي/شراء/بيع/مرجعي) لما المصدر يوفّر أكتر من نوع.
 */
class Rates(val map: Map<String, Double> = emptyMap(), val ts: Long = 0, val src: String = "") {
    fun unitRate(unit: String, karat: Int?): Double {
        if (unit == "EGP") return 1.0
        if (unit == "g") {
            val k = (karat ?: 0).let { if (it == 0) 21 else it }
            map["gold$k"]?.takeIf { it != 0.0 }?.let { return it }
            for (b in listOf(24, 21, 18)) map["gold$b"]?.takeIf { it != 0.0 }?.let { return it * k / b }
            return 0.0
        }
        return map[unit.lowercase()] ?: 0.0
    }
    fun rateOf(a: Account) = unitRate(a.unit, a.karat)
    fun has(unit: String, karat: Int? = null) = unitRate(unit, karat) > 0
    /** عمر السعر بالأيام (null = مفيش سعر). stale بعد أكتر من staleDays. */
    fun ageDays(now: Long): Int? = if (ts <= 0) null else ((now - ts) / 86_400_000L).toInt()
    fun isStale(now: Long, staleDays: Int = 2) = ageDays(now)?.let { it >= staleDays } ?: true

    companion object {
        val EMPTY = Rates()
        @Suppress("UNCHECKED_CAST") fun fromState(r: Map<String, Any?>?): Rates {
            if (r == null) return EMPTY
            val m = LinkedHashMap<String, Double>(); r.forEach { (k, v) -> if (k != "ts" && k != "src" && v is Number) m[k] = v.toDouble() }
            if (m["gold"] != null && m["gold21"] == null) m["gold21"] = m["gold"]!!; m.remove("gold")
            return Rates(m, (r["ts"] as? Number)?.toLong() ?: 0L, r["src"]?.toString() ?: "")
        }
    }
}

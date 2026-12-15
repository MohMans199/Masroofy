package dev.masroofy.core

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

/**
 * منطق الجمعيات والأقساط والأهداف والاستثمارات والتقويم: نسخة مطابقة لدوال الموقع 1.6.x (jamStats / billNext / goalStats / upcoming ...).
 * شغّال على صيغة الموقع (J) لأن حقول زي idx (رقم قسط الجمعية) و mk (شهر القسط) موجودة في الحركة الأصلية بس.
 * `txs` = الحركات الحية (غير المحذوفة) بصيغة الموقع.
 */
object Items {
    private fun d(x: Any?) = WebSync.num(x)
    private fun s(x: Any?) = x?.toString() ?: ""

    /** monthDate(ym,k,day) في الموقع: أول الشهر + k شهر، واليوم مقصوص على عدد أيام الشهر. */
    fun monthDate(ym: String, k: Int, day: Int): LocalDate {
        val (y, m) = ym.split("-").map { it.toInt() }
        val first = LocalDate.of(y, m, 1).plusMonths(k.toLong())
        return first.withDayOfMonth(min(max(1, if (day == 0) 1 else day), first.lengthOfMonth()))
    }
    fun jamDate(j: J, i: Int) = monthDate(s(j["start"]), i - 1, d(j["payDay"]).toInt())
    fun jamPayoutDate(j: J) = monthDate(s(j["start"]), d(j["myTurn"]).toInt() - 1, (d(j["payoutDay"]).takeIf { it != 0.0 } ?: d(j["payDay"])).toInt())

    data class JamStats(val paid: Double, val np: Int, val got: Double, val paidIdx: Set<Int>, val totalOwe: Double, val payout: Double, val leftToPay: Double, val received: Boolean)
    fun jamStats(j: J, txs: List<J>): JamStats {
        var paid = 0.0; var np = 0; var got = 0.0; val idx = HashSet<Int>()
        for (t in txs) { if (s(t["ref"]) != s(j["id"])) continue
            if (t["t"] == "jpay") { paid += d(t["amt"]); np++; idx += d(t["idx"]).toInt() } else if (t["t"] == "jget") got += d(t["amt"]) }
        val totalOwe = d(j["monthly"]) * d(j["months"]); val payout = d(j["payout"]).takeIf { it != 0.0 } ?: totalOwe
        return JamStats(paid, np, got, idx, totalOwe, payout, max(0.0, totalOwe - paid), got > 0)
    }
    /** قبل القبض: اللي دفعته أصل ليك. بعد القبض: باقي الأقساط التزام عليك. */
    fun jamNet(j: J, txs: List<J>): Double { val st = jamStats(j, txs); return if (st.received) -st.leftToPay else st.paid }
    fun jamsNet(jams: List<J>, txs: List<J>) = jams.sumOf { jamNet(it, txs) }
    fun invValue(invs: List<J>) = invs.filter { it["sold"] != true }.sumOf { d(it["value"]) }

    data class BillNext(val date: LocalDate, val mk: String)
    fun billNext(b: J, txs: List<J>, today: LocalDate): BillNext? {
        val paid = txs.filter { s(it["ref"]) == s(b["id"]) }.map { s(it["mk"]) }.toSet()
        val ym = s(b["start"]).ifEmpty { today.toString().take(7) }; val (y, m) = ym.split("-").map { it.toInt() }
        val months = d(b["months"]).toInt().let { if (it == 0) 9999 else it }
        val maxK = min(months - 1, (today.year - y) * 12 + (today.monthValue - m) + 1)
        for (k in 0..maxK) { val dt = monthDate(ym, k, d(b["day"]).toInt()); val mk = "%04d-%02d".format(dt.year, dt.monthValue); if (mk !in paid) return BillNext(dt, mk) }
        return null
    }

    /** قاعدة الـ30 يوم: البند اللي خلص بيفضل في الأرشيف 30 يوم من تاريخ إقفاله، وبعدها بيختفي من العرض الافتراضي (مفيش أي مسح). */
    const val ARCH_DAYS = 30
    fun archRecent(closedAt: String, today: LocalDate): Boolean {
        if (closedAt.isBlank()) return true
        val d = runCatching { LocalDate.parse(closedAt.take(10)) }.getOrNull() ?: return true
        return !d.isBefore(today.minusDays(ARCH_DAYS.toLong()))
    }
    /** تاريخ إقفال أي بند = آخر حركة عليه (فاضي لو مفيش حركات). */
    fun closedAt(txs: List<J>, id: String): String = txs.filter { s(it["ref"]) == id }.map { s(it["ts"]) }.maxOrNull() ?: ""
    /** قسط/فاتورة: آخر حركة، أو آخر شهر مستحق لو الشهور خلصت من غير حركة. */
    fun billClosedAt(b: J, txs: List<J>): String {
        val last = closedAt(txs, s(b["id"])); if (last.isNotEmpty()) return last
        val months = d(b["months"]).toInt(); val ym = s(b["start"]); if (months <= 0 || ym.isEmpty()) return ""
        return monthDate(ym, months - 1, d(b["day"]).toInt()).toString()
    }
    /** هدف اتحقق: تاريخ الحركة اللي خلّصت الهدف. */
    fun goalClosedAt(g: J): String {
        val adds = (g["adds"] as? List<*>)?.mapNotNull { it as? Map<*, *> }?.sortedBy { s(it["ts"]) } ?: return ""
        var t = 0.0
        for (a in adds) { t += d(a["amt"]); if (t >= d(g["target"])) return s(a["ts"]) }
        return adds.lastOrNull()?.let { s(it["ts"]) } ?: ""
    }
    /** جمعية خلصت: دفعت كل الأقساط وقبضت. */
    fun jamFinished(j: J, txs: List<J>): Boolean { val st = jamStats(j, txs); return st.leftToPay <= 0.5 && st.received }

    data class GoalStats(val saved: Double, val left: Double, val monthsLeft: Int?, val needPerMonth: Double?)
    fun goalStats(g: J, today: LocalDate): GoalStats {
        val saved = (g["adds"] as? List<*>)?.sumOf { d((it as? Map<*, *>)?.get("amt")) } ?: 0.0
        val left = max(0.0, d(g["target"]) - saved)
        val dl = s(g["deadline"]); var mo: Int? = null
        if (dl.length >= 10) runCatching { val dd = LocalDate.parse(dl.take(10)); mo = max(1, (dd.year - today.year) * 12 + dd.monthValue - today.monthValue) }
        return GoalStats(saved, left, mo, mo?.let { left / it })
    }

    data class Event(val date: LocalDate, val title: String, val sub: String, val amt: Double, val kind: String, val id: String, val sg: Int, val late: Boolean)
    /** التقويم/التنبيهات: أقساط الجمعيات، قبض الجمعية، مواعيد الديون، الأقساط والفواتير. */
    fun upcoming(days: Int, jams: List<J>, debts: List<J>, bills: List<J>, txs: List<J>, today: LocalDate, debtLeft: (J) -> Double): List<Event> {
        val out = ArrayList<Event>(); val lim = today.plusDays(days.toLong())
        fun add(dt: LocalDate, title: String, sub: String, amt: Double, kind: String, id: String, sg: Int) { if (!dt.isAfter(lim)) out += Event(dt, title, sub, amt, kind, id, sg, dt.isBefore(today)) }
        for (j in jams) { val st = jamStats(j, txs)
            for (i in 1..d(j["months"]).toInt()) { if (i in st.paidIdx) continue; add(jamDate(j, i), s(j["name"]), "قسط جمعية", d(j["monthly"]), "jam", s(j["id"]), -1); break }
            if (!st.received) add(jamPayoutDate(j), s(j["name"]), "ميعاد قبض الجمعية", st.payout, "jam", s(j["id"]), 1) }
        for (db in debts) { val left = debtLeft(db); val due = s(db["due"]); if (left > 0 && due.length >= 10) runCatching { add(LocalDate.parse(due.take(10)), s(db["who"]), if (db["dir"] == "forMe") "ميعاد تحصيل" else "ميعاد سداد", left, "debt", s(db["id"]), if (db["dir"] == "forMe") 1 else -1) } }
        for (b in bills) billNext(b, txs, today)?.let { add(it.date, s(b["name"]), "قسط / فاتورة", d(b["amt"]), "bill", s(b["id"]), -1) }
        return out.sortedBy { it.date }
    }

    /** زكاة تقديرية زي الموقع: النصاب = 85 جم ذهب عيار 24، 2.5% لو الصافي وصل النصاب. */
    data class Zakat(val total: Double, val debt: Double, val net: Double, val nisab: Double, val due: Double)
    fun zakat(assets: Double, debt: Double, g24: Double): Zakat {
        val net = max(0.0, assets - debt); val nisab = 85 * g24
        return Zakat(assets, debt, net, nisab, if (g24 > 0 && net >= nisab) net * 0.025 else 0.0)
    }
}

/** أحداث شهر معيّن للتقويم (calEvents في الموقع). m = شهر من 1 لـ 12. */
data class CalEvent(val date: LocalDate, val title: String, val sub: String, val amt: Double, val sg: Int, val kind: String, val id: String, val done: Boolean)
fun Items.monthEvents(y: Int, m: Int, jams: List<J>, debts: List<J>, bills: List<J>, txs: List<J>, today: LocalDate, debtLeft: (J) -> Double): List<CalEvent> {
    val ev = ArrayList<CalEvent>()
    fun inM(d: LocalDate) = d.year == y && d.monthValue == m
    fun dd(x: Any?) = WebSync.num(x)
    fun ss(x: Any?) = x?.toString() ?: ""
    for (j in jams) { val st = jamStats(j, txs)
        for (i in 1..dd(j["months"]).toInt()) { val d = jamDate(j, i); if (inM(d)) ev += CalEvent(d, ss(j["name"]), "قسط جمعية" + (if (i in st.paidIdx) " (اتدفع)" else ""), dd(j["monthly"]), -1, "jam", ss(j["id"]), i in st.paidIdx) }
        if (!st.received) { val d = jamPayoutDate(j); if (inM(d)) ev += CalEvent(d, ss(j["name"]), "قبض الجمعية", st.payout, 1, "jam", ss(j["id"]), false) } }
    for (x in debts) { val left = debtLeft(x); val due = ss(x["due"]); if (due.length >= 10 && left > 0.5) runCatching { val d = LocalDate.parse(due.take(10)); if (inM(d)) ev += CalEvent(d, ss(x["who"]), if (x["dir"] == "forMe") "ميعاد تحصيل" else "ميعاد سداد", left, if (x["dir"] == "forMe") 1 else -1, "debt", ss(x["id"]), false) } }
    for (b in bills) { val ym = ss(b["start"]).ifEmpty { today.toString().take(7) }; val (sy, sm) = ym.split("-").map { it.toInt() }; val k = (y - sy) * 12 + (m - sm)
        val months = dd(b["months"]).toInt().let { if (it == 0) 9999 else it }; if (k < 0 || k >= months) continue
        val d = monthDate(ym, k, dd(b["day"]).toInt()); val mk = "%04d-%02d".format(d.year, d.monthValue); val done = txs.any { ss(it["ref"]) == ss(b["id"]) && ss(it["mk"]) == mk }
        ev += CalEvent(d, ss(b["name"]), "قسط / فاتورة" + (if (done) " (اتدفع)" else ""), dd(b["amt"]), -1, "bill", ss(b["id"]), done) }
    return ev
}

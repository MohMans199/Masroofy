package dev.masroofy.core

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.round

/** التنبيهات والميزانيات والتوقع والمساعد المحلي. كله بيشتغل على جهازك من غير أي اتصال، ومفيش بيانات بتخرج. نفس منطق الموقع (alertsList / monthSpend / forecast / askLocal). */
object Advisor {
    private fun fmt(x: Double) = if (kotlin.math.abs(x - Math.round(x)) < 0.005) String.format(java.util.Locale.US, "%,d", Math.round(x)) else String.format(java.util.Locale.US, "%,.2f", x)
    fun normAr(s: String) = s.replace(Regex("[ً-ْـ]"), "").replace(Regex("[أإآ]"), "ا").replace("ى", "ي").replace("ة", "ه").lowercase()

    data class Alert(val level: String, val text: String, val kind: String = "", val id: String = "")   // level: bad | warn | info
    fun monthSpend(txs: List<Tx>, cat: String, ym: String) = txs.filter { it.type == TxType.OUT && it.cat == cat && it.ts.startsWith(ym) }.sumOf { it.egp }

    fun budgetAlerts(budgets: Map<String, Double>, txs: List<Tx>, ym: String): List<Alert> = budgets.filter { it.value > 0 }.mapNotNull { (c, b) ->
        val s = monthSpend(txs, c, ym); val r = s / b
        when { r >= 1 -> Alert("bad", "عديت ميزانية $c: ${fmt(s)} من ${fmt(b)}", "budgets"); r >= .9 -> Alert("warn", "وصلت 90% من ميزانية $c (${fmt(s)} من ${fmt(b)})", "budgets")
            r >= .7 -> Alert("info", "وصلت 70% من ميزانية $c (${fmt(s)} من ${fmt(b)})", "budgets"); else -> null } }

    private fun dayLbl(d: LocalDate, today: LocalDate): String { val n = java.time.temporal.ChronoUnit.DAYS.between(today, d).toInt()
        return if (n < 0) "متأخر ${-n} يوم" else if (n == 0) "النهارده" else if (n == 1) "بكرة" else "بعد $n يوم" }

    fun alerts(l: Ledger, upcoming: List<Items.Event>, goals: List<J>, trustsJ: List<J>, budgets: Map<String, Double>, today: LocalDate, pendingSync: Int, lastBackupDaysAgo: Int?): List<Alert> {
        val out = ArrayList<Alert>()
        upcoming.forEach { u -> val n = java.time.temporal.ChronoUnit.DAYS.between(today, u.date).toInt()
            out += Alert(if (u.late) "bad" else if (n <= 1) "warn" else "info", "${u.title}: ${u.sub} ${fmt(u.amt)} جنيه (${dayLbl(u.date, today)})", u.kind, u.id) }
        out += budgetAlerts(budgets, l.txs, today.toString().take(7))
        trustsJ.forEach { tj -> val st = l.trustStats(Trust(tj["id"].toString(), tj["name"]?.toString() ?: "")); if (st.borrowed > 0.5) out += Alert("bad", "لازم ترجّع ${fmt(st.borrowed)} جنيه لأمانة \"${tj["name"]}\"", "trust", tj["id"].toString()) }
        goals.forEach { g -> val adds = (g["adds"] as? List<*>)?.sumOf { WebSync.num((it as? Map<*, *>)?.get("amt")) } ?: 0.0; val tg = WebSync.num(g["target"]); if (tg > 0 && adds >= tg) out += Alert("info", "وصلت لهدف \"${g["name"]}\"", "goals") }
        if (pendingSync > 0) out += Alert("warn", "فيه $pendingSync تعديل لسه ما اترفعش للحساب (لما النت يرجع هيترفع لوحده).", "sync")
        if (l.txs.size > 20 && (lastBackupDaysAgo == null || lastBackupDaysAgo > 30)) out += Alert("info", "عدّى أكتر من 30 يوم من آخر نسخة احتياطية. اعمل نسخة من صفحة النسخ الاحتياطي.", "backup")
        val o = mapOf("bad" to 0, "warn" to 1, "info" to 2); return out.sortedBy { o[it.level] ?: 2 }
    }

    data class Forecast(val avg: Double, val projOut: Double, val left: Int, val liq: Double, val endLiq: Double, val dues: Double)
    fun forecast(l: Ledger, today: LocalDate, dues: Double): Forecast {
        val dim = today.lengthOfMonth(); val dom = today.dayOfMonth; val left = dim - dom
        val out = l.flow { it.ts.startsWith(today.toString().take(7)) }.expense; val avg = if (dom > 0) out / dom else 0.0
        val liq = l.liquidMine(); val more = avg * left
        return Forecast(avg, out + more, left, liq, liq - more - dues, dues)
    }

    private val PL = mapOf("day" to "النهارده", "week" to "آخر 7 أيام", "month" to "الشهر ده", "last" to "الشهر اللي فات", "year" to "السنة دي")
    private fun period(txs: List<Tx>, p: String, today: LocalDate): List<Tx> = when (p) {
        "day" -> txs.filter { it.ts.startsWith(today.toString()) }
        "week" -> { val from = today.minusDays(6).toString(); txs.filter { it.ts.take(10) >= from } }
        "last" -> { val m = today.withDayOfMonth(1).minusMonths(1).toString().take(7); txs.filter { it.ts.startsWith(m) } }
        "year" -> txs.filter { it.ts.startsWith(today.year.toString()) }
        else -> txs.filter { it.ts.startsWith(today.toString().take(7)) } }

    /** مساعد محلي بالقواعد (مش نموذج لغوي): بيفهم أسئلة الرصيد والمصروف والدخل والبنود والميزانية والتوقع. */
    fun answer(q0: String, l: Ledger, outCats: List<String>, inCats: List<String>, budgets: Map<String, Double>, today: LocalDate, dues: Double = 0.0): String {
        val q = normAr(q0); fun has(r: String) = Regex(r).containsMatchIn(q)
        val p = if (has("النهارد|اليوم")) "day" else if (has("اسبوع")) "week" else if (has("(الشهر)?.*(اللي فات|الماضي|الفايت)") && has("شهر")) "last" else if (has("سنه|السنه")) "year" else "month"
        val L = period(l.txs, p, today).filter { it.type == TxType.IN || it.type == TxType.OUT }
        val ins = L.filter { it.type == TxType.IN }.sumOf { it.egp }; val outs = L.filter { it.type == TxType.OUT }; val out = outs.sumOf { it.egp }
        val byOut = outs.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.egp } to e.value.size }
        val oc = outCats.firstOrNull { q.contains(normAr(it)) }; val ic = inCats.firstOrNull { q.contains(normAr(it)) }
        val pl = PL[p]!!
        if (oc != null && !has("دخل|جاني")) { val v = byOut[oc] ?: (0.0 to 0); val prev = if (p == "month") monthSpend(l.txs, oc, today.withDayOfMonth(1).minusMonths(1).toString().take(7)) else 0.0
            return "صرفت على $oc $pl: ${fmt(v.first)} جنيه في ${v.second} حركة." + (if (prev > 0 && p == "month") " والشهر اللي فات كان ${fmt(prev)} جنيه." else "") }
        if (ic != null && has("دخل|جه|جاني|ايراد")) { val x = L.filter { it.type == TxType.IN && it.cat == ic }; return "دخلك من $ic $pl: ${fmt(x.sumOf { it.egp })} جنيه في ${x.size} حركة." }
        if (has("ميزاني|التزم")) { val e = budgets.filter { it.value > 0 }; if (e.isEmpty()) return "لسه ما حدّدتش ميزانيات. افتح صفحة الميزانيات وحدّد حد لكل بند."
            return e.entries.joinToString("\n") { (c, b) -> val s = monthSpend(l.txs, c, today.toString().take(7)); "$c: ${fmt(s)} من ${fmt(b)} (${round(s / b * 100).toInt()}%) ${if (s > b) "⚠ عديت" else if (s >= b * .9) "⚠ قربت" else "✓"}" } }
        if (has("زاد|زياد|ارتفع|مقارن")) { val cur = period(l.txs, "month", today).filter { it.type == TxType.OUT }.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.egp } }
            val prv = period(l.txs, "last", today).filter { it.type == TxType.OUT }.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.egp } }
            val ch = cur.mapNotNull { (c, v) -> val pv = prv[c] ?: 0.0; if (pv > 0 && v > pv * 1.25 && v - pv >= 100) Triple(c, v, pv) else null }.sortedByDescending { it.second - it.third }
            return if (ch.isEmpty()) "مفيش بند زاد بشكل ملحوظ عن الشهر اللي فات." else ch.joinToString("\n") { (c, v, pv) -> "$c: +${round((v - pv) / pv * 100).toInt()}% (${fmt(pv)} ← ${fmt(v)})" } }
        if (has("توقع|هيتبقي|اخر الشهر|نهايه الشهر")) { val f = forecast(l, today, dues)
            return if (f.avg > 0) "بمعدل ${fmt(f.avg)} جنيه في اليوم، المتوقع تصرف ${fmt(f.projOut)} جنيه الشهر ده، وتفضل معاك سيولة حوالي ${fmt(f.endLiq)} جنيه آخر الشهر (بعد أقساط ومواعيد جاية ${fmt(f.dues)}). ده تقدير مش مضمون." else "سجّل مصروفات أكتر الأول عشان أقدر أتوقع." }
        if (has("اكتر|اعلي|اكبر|استهلك")) { val t = byOut.entries.maxByOrNull { it.value.first }; return if (t != null) "أكتر بند استهلك فلوسك $pl: ${t.key} بـ ${fmt(t.value.first)} جنيه (${if (out > 0) round(t.value.first / out * 100).toInt() else 0}% من مصروفك)." else "مفيش مصروفات $pl." }
        if (has("رصيد|املك|اجمالي|ثروه|معايا|فلوسي")) return "أنت تملك فعلًا: ${fmt(l.netWorth())} جنيه (بعد خصم الأمانات والديون).\nسيولتك: ${fmt(l.liquidMine())} جنيه · ليك عند الناس: ${fmt(l.owedToMe())} · عليك: ${fmt(l.iOwe())}"
        if (has("صرف|مصروف|دفع")) return "صرفك $pl: ${fmt(out)} جنيه في ${outs.size} حركة، ودخلك ${fmt(ins)} جنيه."
        if (has("دخل|ايراد")) return "دخلك $pl: ${fmt(ins)} جنيه."
        return "مش فاهم السؤال كويس. جرّب مثلًا: \"صرفت كام على المواصلات الشهر ده؟\" أو \"إيه أكتر بند؟\" أو \"رصيدي كام؟\" أو \"هل ملتزم بالميزانية؟\"."
    }
}

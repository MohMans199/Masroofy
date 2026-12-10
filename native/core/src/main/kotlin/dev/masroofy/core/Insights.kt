package dev.masroofy.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

/**
 * "التحليل الذكي" — نفس منطق الموقع (insights) لكن في النواة، فبيشتغل على الجهاز من غير نت.
 * كل النصوص عربية قصيرة، ومفيش أي بيانات بتخرج من الجهاز.
 * level: "" عادي، "warn" تحذير، "bad" خطر (بتتحوّل لألوان في الواجهة).
 */
object Insights {
    data class Note(val level: String, val text: String, val kind: String = "")

    fun fmt(x: Double): String =
        if (abs(x - Math.round(x)) < 0.005) String.format(java.util.Locale.US, "%,d", Math.round(x))
        else String.format(java.util.Locale.US, "%,.2f", x)

    private fun pct(a: Double, b: Double): Int = if (b > 0) Math.round(a / b * 100).toInt() else 0
    private fun ym(d: LocalDate) = String.format(java.util.Locale.US, "%04d-%02d", d.year, d.monthValue)

    /** عدد مرات وإجمالي صرف بند معيّن في شهر معيّن (بالجنيه). */
    fun catSpend(txs: List<Tx>, cat: String, ym: String): Pair<Int, Double> {
        var n = 0; var s = 0.0
        for (t in txs) if (t.type == TxType.OUT && t.cat == cat && t.ts.startsWith(ym)) { n++; s += t.egp }
        return n to s
    }

    /** اقتراح لحظي وقت تسجيل مصروف: بند معيّن، الشهر ده، والميزانية لو موجودة. */
    fun forCategory(l: Ledger, cat: String, today: LocalDate, budgets: Map<String, Double>): Note? {
        val c = cat.trim(); if (c.isEmpty()) return null
        val (n, s) = catSpend(l.txs, c, ym(today))
        val b = budgets[c] ?: 0.0
        val head = if (n <= 1) "أول مرة تسجل \"$c\" الشهر ده." else "صرفت على \"$c\" $n مرة الشهر ده بإجمالي ${fmt(s)} جنيه."
        if (b > 0) {
            val after = s + 0.0
            return when {
                after >= b -> Note("bad", "$head عدّيت ميزانية البند (${fmt(b)} جنيه).", "budgets")
                after >= b * 0.8 -> Note("warn", "$head قربت من ميزانية البند: ${fmt(after)} من ${fmt(b)}.", "budgets")
                else -> Note("", "$head فاضل من ميزانية البند ${fmt(b - after)} جنيه.", "budgets")
            }
        }
        if (n == 0) return Note("", "أول مرة تسجل \"$c\" الشهر ده. لو بقى مصروف متكرر اعمله ميزانية من الميزانيات.", "cat")
        return Note("", head + " متوسط المرة ${fmt(s / n)} جنيه.", "cat")
    }

    /** التحليل الكامل زي صفحة الرئيسية في الموقع. */
    fun forLedger(l: Ledger, budgets: Map<String, Double>, today: LocalDate = LocalDate.now(), staleRateDays: Int = 3): List<Note> {
        val out = ArrayList<Note>()
        val txs = l.txs
        if (txs.isEmpty()) { out += Note("", "لسه مفيش حركات. سجّل أول حركة وهتلاقي هنا تحليل مصروفك أول بأول."); return out }

        val ymNow = ym(today); val month = txs.filter { it.ts.startsWith(ymNow) }
        val dim = today.lengthOfMonth(); val dom = today.dayOfMonth; val left = dim - dom + 1
        val monthOut = month.filter { it.type == TxType.OUT }.sumOf { it.egp }
        val monthIn = month.filter { it.type == TxType.IN }.sumOf { it.egp }
        val liq = l.liquidMine()

        val todayStr = today.toString()
        if (txs.none { it.ts.startsWith(todayStr) && (it.type == TxType.IN || it.type == TxType.OUT) })
            out += Note("", "لسه مسجلتش أي حركة النهارده. سجّل أول بأول علشان الحساب يفضل دقيق.", "today")

        // أكتر بند صرف
        val byCat = LinkedHashMap<String, Double>()
        month.filter { it.type == TxType.OUT }.forEach { t -> if (t.cat.isNotBlank()) byCat[t.cat] = (byCat[t.cat] ?: 0.0) + t.egp }
        val top = byCat.entries.sortedByDescending { it.value }.firstOrNull()
        if (top != null && top.value > 0)
            out += Note("", "أكتر حاجة بتصرف فيها الشهر ده: ${top.key} (${fmt(top.value)} جنيه، ${pct(top.value, monthOut)}% من مصروفك).", "cat")

        // معدل الصرف والسيولة
        if (monthOut > 0 && liq > 0) {
            val avg = monthOut / dom
            val days = (liq / avg).toInt()
            out += Note(if (days < left) "warn" else "", "معدل صرفك ${fmt(avg)} جنيه في اليوم. سيولتك (بعد خصم الأمانات) ${fmt(liq)} تكفي حوالي $days يوم، وفاضل $left يوم في الشهر.", "flow")
            out += Note("", "لو كملت بنفس المعدل هتصرف حوالي ${fmt(avg * dim)} جنيه الشهر ده. تقدر تصرف ${fmt(liq / max(1, left))} جنيه في اليوم بأمان.", "flow")
        }

        // تسريب: مصروفات صغيرة متكررة آخر 30 يوم
        val cutoff = today.minusDays(30)
        val small = LinkedHashMap<String, Pair<Int, Double>>()
        txs.filter { it.type == TxType.OUT && runCatching { LocalDate.parse(it.ts.take(10)) }.getOrNull()?.isAfter(cutoff) == true }
            .forEach { t -> if (t.cat.isNotBlank()) { val c = small[t.cat] ?: (0 to 0.0); small[t.cat] = (c.first + 1) to (c.second + t.egp) } }
        val leak = small.entries.filter { it.value.first >= 5 && it.value.second / it.value.first <= 120 }.sortedByDescending { it.value.second }.firstOrNull()
        if (leak != null) out += Note("warn", "فلوسك بتضيع في مصروفات صغيرة ومتكررة على ${leak.key}: ${leak.value.first} مرة بإجمالي ${fmt(leak.value.second)} جنيه في 30 يوم.", "leak")

        // مقارنة الأسبوع
        fun weekOut(fromDays: Long): Double = txs.filter { t ->
            if (t.type != TxType.OUT) return@filter false
            val d = runCatching { LocalDate.parse(t.ts.take(10)) }.getOrNull() ?: return@filter false
            val back = ChronoUnit.DAYS.between(d, today)
            back >= fromDays && back < fromDays + 7
        }.sumOf { it.egp }
        val w0 = weekOut(0); val w1 = weekOut(7)
        if (w0 > 0 && w1 > 0) {
            val c = Math.round((w0 - w1) / w1 * 100).toInt()
            if (abs(c) >= 10) out += if (c > 0) Note("warn", "صرفك آخر 7 أيام أعلى بـ $c% من الأسبوع اللي قبله.", "week")
            else Note("", "صرفك آخر 7 أيام أقل بـ ${-c}% من الأسبوع اللي قبله. كمّل.", "week")
        }

        // أكبر مصدر دخل
        val byIn = LinkedHashMap<String, Double>()
        month.filter { it.type == TxType.IN }.forEach { t -> if (t.cat.isNotBlank()) byIn[t.cat] = (byIn[t.cat] ?: 0.0) + t.egp }
        val ti = byIn.entries.sortedByDescending { it.value }.firstOrNull()
        if (ti != null) {
            val prevYm = ym(today.minusMonths(1))
            val prev = txs.filter { it.type == TxType.IN && it.cat == ti.key && it.ts.startsWith(prevYm) }.sumOf { it.egp }
            out += if (prev > 0 && ti.value > prev * 1.1)
                Note("", "دخلك من ${ti.key} زاد ${pct(ti.value - prev, prev)}% عن الشهر اللي فات. ده مصدر يستاهل تشتغل عليه أكتر.", "in")
            else Note("", "أكبر مصدر دخل الشهر ده: ${ti.key} (${fmt(ti.value)} جنيه، ${pct(ti.value, monthIn)}% من دخلك).", "in")
        }

        // نسبة التوفير
        if (monthIn > 0) {
            val sv = Math.round((monthIn - monthOut) / monthIn * 100).toInt()
            if (sv < 10) out += Note("bad", "المتبقي من دخلك الشهر ده $sv% بس. جرّب تحوش 10% من أي مبلغ أول ما يدخل لك.", "save")
            else if (sv >= 20) out += Note("", "بتحوش $sv% من دخلك الشهر ده. ممتاز.", "save")
        }

        // الميزانيات
        budgets.filter { it.value > 0 }.forEach { (c, b) ->
            val s = byCat[c] ?: 0.0
            if (s >= b * 0.8) out += Note(if (s >= b) "bad" else "warn",
                if (s >= b) "عديت ميزانية $c: صرفت ${fmt(s)} من ${fmt(b)}." else "قربت توصل لحد ميزانية $c: ${fmt(s)} من ${fmt(b)}.", "budgets")
        }

        // الأمانات
        l.trusts.forEach { tr ->
            val h = l.trustStats(tr)
            if (h.borrowed > 0.5) out += Note("bad", "سحبت ${fmt(h.borrowed)} جنيه من أمانة \"${tr.name}\" لنفسك. لازم ترجّعهم ويتسجل من صفحة الأمانة.", "trust")
            if (h.rec > 0 && h.left < 0) out += Note("bad", "أمانة \"${tr.name}\": صرفت أكتر من اللي استلمته بـ ${fmt(-h.left)} جنيه. راجع الحركات.", "trust")
        }

        // الأسعار
        val age = l.priceBook.ageDays(System.currentTimeMillis())
        if (l.accounts.any { !it.archived && it.unit != "EGP" } && (age == null || age >= staleRateDays))
            out += Note("warn", if (age == null) "لسه ما حدّدتش أسعار الذهب أو العملات، فالإجمالي مش دقيق." else "الأسعار اتحدّثت من $age يوم. حدّثها علشان الإجمالي يفضل دقيق.", "rates")

        if (l.owedToMe() > 0) out += Note("warn", "لك فلوس عند الناس بـ ${fmt(l.owedToMe())} جنيه. حاول تحصّلها.", "debts")
        if (l.iOwe() > 0) out += Note("warn", "عليك ${fmt(l.iOwe())} جنيه للناس. سداد الدين غالبًا أولى من أي استثمار.", "debts")

        val order = mapOf("bad" to 0, "warn" to 1, "" to 2)
        return out.sortedBy { order[it.level] ?: 2 }
    }
}

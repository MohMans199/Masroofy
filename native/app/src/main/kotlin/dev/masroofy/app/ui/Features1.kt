package dev.masroofy.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.masroofy.core.*
import java.time.LocalDate
import androidx.compose.foundation.lazy.LazyListScope

// ============================ الأرشيف (قاعدة الـ30 يوم) ============================
/** المقفول في آخر 30 يوم ظاهر، والأقدم بيتفتح بزرار. عرض بس — مفيش أي مسح للبيانات. */
private fun LazyListScope.archiveBlock(label: String, recent: List<Map<String, Any?>>, old: List<Map<String, Any?>>,
                                       showOld: Boolean, onToggle: () -> Unit, row: @Composable (Map<String, Any?>) -> Unit) {
    if (recent.isEmpty() && old.isEmpty()) return
    val show = if (showOld) recent + old else recent
    item { Text(if (show.isEmpty()) label else "$label · ${show.size}", style = MaterialTheme.typography.titleMedium) }
    items(show, key = { "arch-" + str(it["id"]) }) { row(it) }
    if (old.isNotEmpty()) item { OutlinedButton({ onToggle() }) { Text(if (showOld) "اخفي الأرشيف القديم" else "اعرض الأرشيف القديم (${old.size})") } }
    item { Note("دي حاجات خلصت واتقفلت. بتفضل هنا ${Items.ARCH_DAYS} يوم من تاريخ الإقفال وبعدها بتختفي من العرض — بياناتها لسه محفوظة وبتتحسب في التقارير والإجماليات.") }
}
/** يقسم المقفولين لـ(حديث، أقدم من 30 يوم) بترتيب تاريخ الإقفال. */
private fun archSplit(list: List<Map<String, Any?>>, today: LocalDate, closed: (Map<String, Any?>) -> String): Pair<List<Map<String, Any?>>, List<Map<String, Any?>>> {
    val sorted = list.sortedByDescending { closed(it) }
    return sorted.filter { Items.archRecent(closed(it), today) } to sorted.filter { !Items.archRecent(closed(it), today) }
}

// ============================ الديون ============================
@Composable fun DebtsScreen(env: Env, onBack: () -> Unit) {
    val debts by env.repo.debtItems.collectAsStateWithLifecycle(initialValue = emptyList())
    var dir by remember { mutableStateOf("forMe") }; var open by remember { mutableStateOf<String?>(null) }
    var form by remember { mutableStateOf<String?>(null) }   // "new" | "edit" | "pay"
    var showOld by remember { mutableStateOf(false) }
    val cur = debts.firstOrNull { it["id"] == open }
    if (open != null && cur == null) open = null
    if (cur == null) {
        val list = debts.filter { it["dir"] == dir }; val act = list.filter { env.debtLeft(it) > 0.5 }
        val (done, doneOld) = archSplit(list.filter { env.debtLeft(it) <= 0.5 }, LocalDate.now()) { Items.closedAt(env.txs, str(it["id"])) }
        Page("الديون", onBack) {
            item { Seg(listOf("forMe" to "ليا عند الناس", "onMe" to "عليّا للناس"), dir) { dir = it } }
            item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) { Kv(if (dir == "forMe") "إجمالي اللي ليك" else "إجمالي اللي عليك", money(if (dir == "forMe") env.ledger.owedToMe() else env.ledger.iOwe())) } } }
            if (act.isEmpty()) item { Note(if (dir == "forMe") "مفيش ديون ليك عند حد." else "مفيش ديون عليك لحد.") }
            items(act, key = { str(it["id"]) }) { x -> Tile(str(x["who"]), (if (str(x["due"]).isNotEmpty()) "الميعاد ${x["due"]} · " else "") + "الأصل ${fmt(num(x["principal"]))}", money(env.debtLeft(x))) { open = str(x["id"]) } }
            archiveBlock("أرشيف الديون", done, doneOld, showOld, { showOld = !showOld }) { x ->
                val paid = num(x["principal"]) - env.debtLeft(x); val closed = Items.closedAt(env.txs, str(x["id"]))
                Tile(str(x["who"]) + " (اتسدد)", "الأصل ${fmt(num(x["principal"]))} · اتسدد ${fmt(paid)}" + (if (closed.length >= 10) " · قفل ${closed.take(10)}" else ""), money(0.0)) { open = str(x["id"]) } }
            item { Big(if (dir == "forMe") "+ سلّفت حد" else "+ استلفت من حد", { form = "new" }) }
        }
    } else {
        val left = env.debtLeft(cur); val f = cur["dir"] == "forMe"; val paid = num(cur["principal"]) - left
        Page(str(cur["who"]), { open = null }) {
            item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Text(if (f) "لسه ليك عنده" else "لسه عليك له", style = MaterialTheme.typography.bodyMedium); Text(money(left), style = MaterialTheme.typography.headlineMedium)
                Kv("الأصل", money(num(cur["principal"]))); Kv(if (f) "اتحصّل" else "اتسدد", money(paid)); if (str(cur["due"]).isNotEmpty()) Kv("الميعاد", str(cur["due"])); if (str(cur["note"]).isNotEmpty()) Note(str(cur["note"]))
                Prog(pctOf(paid, num(cur["principal"]))) } } }
            if (left > 0.5) item { Big(if (f) "+ استلمت منه مبلغ" else "+ سددت له مبلغ", { form = "pay" }) } else item { Note("الدين ده اتسدد بالكامل.") }
            item { Big("تعديل / حذف", { form = "edit" }, tonal = true) }
            item { Text("السجل", style = MaterialTheme.typography.titleMedium) }
            val h = env.txsOf(str(cur["id"])); if (h.isEmpty()) item { Note("مفيش حركات على حساب (الدين اتسجل من غير ما يأثر على أي حساب).") } else items(h, key = { str(it["id"]) }) { Tile(txLine(it)) }
        }
    }
    val ts = tsOf(today())
    when (form) {
        "new" -> { val isF = dir == "forMe"
            FormDialog(if (isF) "سلّفت حد" else "استلفت من حد", listOf(F("who", "اسم الشخص"), F("principal", "المبلغ (جنيه)", "num"),
                F("acc", if (isF) "الفلوس خرجت من أنهي حساب؟ (إجباري)" else "الفلوس دخلت على أنهي حساب؟ (إجباري)", "select", accOpts(env, "خارج حساباتي (مش هيأثر على أي رصيد)")),
                F("due", "ميعاد السداد (اختياري)", "date"), F("note", "ملاحظة")), mapOf("who" to "", "principal" to "", "acc" to "", "due" to "", "note" to ""),
                validate = { v -> Actions.debtError(v["who"] ?: "", numOf(v["principal"] ?: ""), (v["acc"] ?: "").isNotEmpty(), true) ?: if ((v["due"] ?: "").isNotEmpty() && !isDate(v["due"]!!)) "التاريخ لازم يبقى 2026-12-31" else null },
                onDismiss = { form = null }) { v -> val r = Actions.newDebt(env.repo.newItemId("debts"), v["who"]!!, dir, numOf(v["principal"]!!), v["acc"]!!, v["due"] ?: "", v["note"] ?: "", ts); env.repo.saveItem("debts", r.item, r.tx) } }
        "edit" -> cur?.let { c -> FormDialog("تعديل دين", listOf(F("who", "اسم الشخص"), F("principal", "المبلغ (جنيه)", "num"), F("due", "ميعاد السداد", "date"), F("note", "ملاحظة")),
            mapOf("who" to str(c["who"]), "principal" to str(c["principal"]).removeSuffix(".0"), "due" to str(c["due"]), "note" to str(c["note"])),
            validate = { v -> Actions.debtError(v["who"] ?: "", numOf(v["principal"] ?: ""), true, false) }, onDelete = { env.repo.deleteItem("debts", str(c["id"])) }, deleteLabel = "حذف الدين وحركاته", onDismiss = { form = null }) { v ->
            val m = LinkedHashMap(c); m["who"] = v["who"]!!.trim(); m["principal"] = numOf(v["principal"]!!); m["due"] = v["due"] ?: ""; m["note"] = (v["note"] ?: "").trim(); env.repo.saveItem("debts", m) } }
        "pay" -> cur?.let { c -> val f = c["dir"] == "forMe"; val left = env.debtLeft(c)
            FormDialog((if (f) "استلمت من " else "سددت لـ ") + str(c["who"]), listOf(F("h", "", "hint", text = { "${if (f) "ليك عنده" else "عليك له"} دلوقتي ${fmt(left)} جنيه من أصل ${fmt(num(c["principal"]))}. اكتب الجزء اللي ${if (f) "استلمته" else "سددته"}." }),
                F("amt", if (f) "استلمت كام؟ (جنيه)" else "سددت كام؟ (جنيه)", "num"), F("acc", if (f) "دخل على أنهي حساب؟ (إجباري)" else "خرج من أنهي حساب؟ (إجباري)", "select", accOpts(env, if (f) "مدخلش أي حساب" else "مخرجش من أي حساب")), F("note", "ملاحظة")),
                mapOf("amt" to "", "acc" to "", "note" to ""), saveLabel = "سجّل", validate = { v -> Actions.debtPayError(left, numOf(v["amt"] ?: ""), (v["acc"] ?: "").isNotEmpty()) }, onDismiss = { form = null }) { v ->
                env.repo.saveItem("debts", null, Actions.debtPay(c, numOf(v["amt"]!!), v["acc"]!!, ts, v["note"] ?: "").tx) } }
    }
}

// ============================ الأمانات ============================
@Composable fun TrustsScreen(env: Env, onBack: () -> Unit) {
    val trusts by env.repo.trustItems.collectAsStateWithLifecycle(initialValue = emptyList())
    var open by remember { mutableStateOf<String?>(null) }; var form by remember { mutableStateOf<String?>(null) }
    var showOld by remember { mutableStateOf(false) }
    val cur = trusts.firstOrNull { it["id"] == open }; if (open != null && cur == null) open = null
    val ts = tsOf(today())
    /* الأمانة المخلّصة (أو المقفولة يدوي) بتخرج من القايمة النشطة وتروح الأرشيف — مفيش أي مسح */
    fun isArch(t: Map<String, Any?>): Boolean = (t["closed"] == true) || env.ledger.trustSettled(str(t["id"]))
    val active = trusts.filter { !isArch(it) }
    val arch = trusts.filter { isArch(it) }
    val (archNew, archOld) = archSplit(arch, LocalDate.now()) { env.ledger.trustClosedAt(str(it["id"])) }
    if (cur == null) {
        Page("الأمانات", onBack) {
            item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) { Kv("إجمالي الأمانات اللي شايلها", money(env.ledger.trustLeftTotal())) } } }
            item { Note("الفلوس دي مش من ملكك، فمش بتدخل في إجمالي أموالك ولا في دخلك ومصروفك.") }
            if (trusts.isEmpty()) item { Note("مفيش أمانات. الأمانة هي فلوس حد سايبها معاك لغرض معين (تبرعات، شراء حاجة لحد).") }
            else if (active.isEmpty()) item { Note("مفيش أمانات نشطة دلوقتي. اللي خلص منها تحت في الأرشيف.") }
            items(active, key = { str(it["id"]) }) { t -> val st = env.trustStats(t)
                Tile(str(t["name"]) + (if (t["closed"] == true) " (مقفولة)" else ""), "صاحب المال: ${str(t["owner"]).ifEmpty { "—" }} · استلمت ${fmt(st.rec)} · صرفت ${fmt(st.spent)} · سلّمت ${fmt(st.ret)}" + (if (st.borrowed > 0.5) "\nسحبت ${fmt(st.borrowed)} لنفسك ولازم ترجّعهم" else ""), money(st.left)) { open = str(t["id"]) } }
            archiveBlock("أرشيف الأمانات", archNew, archOld, showOld, { showOld = !showOld }) { t ->
                val st = env.trustStats(t); val closedAt = env.ledger.trustClosedAt(str(t["id"]))
                Tile(str(t["name"]) + " (خلصت)", "صاحب المال: ${str(t["owner"]).ifEmpty { "—" }} · استلمت ${fmt(st.rec)} · صرفت ${fmt(st.spent)} · سلّمت ${fmt(st.ret)}" + (if (closedAt.length >= 10) " · قفلت ${closedAt.take(10)}" else ""), money(0.0)) { open = str(t["id"]) } }
            item { Big("+ أمانة جديدة", { form = "new" }) }
        }
    } else {
        val st = env.trustStats(cur)
        val settled = env.ledger.trustSettled(str(cur["id"]))
        Page(str(cur["name"]), { open = null }) {
            if (settled) item { Note("الأمانة دي اتسددت بالكامل وخرجت من قايمة الأمانات النشطة، وبقت في الأرشيف. سجلها لسه في الحركات كسجل عادي.") }
            if (st.borrowed > 0.5) item { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) { Text("سحبت ${fmt(st.borrowed)} جنيه من الأمانة دي لنفسك. لازم ترجّعهم. الموجود فعلًا فيها ${fmt(maxOf(0.0, st.physical))} جنيه.", Modifier.padding(16.dp)) } }
            item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Text("المتبقي من الأمانة", style = MaterialTheme.typography.bodyMedium); Text(money(st.left), style = MaterialTheme.typography.headlineMedium)
                Note("صاحب المال: ${str(cur["owner"]).ifEmpty { "—" }}" + (if (str(cur["purpose"]).isNotEmpty()) " · الغرض: ${cur["purpose"]}" else ""))
                Kv("استلمت", money(st.rec)); Kv("صرفت", money(st.spent)); Kv("سلّمت", money(st.ret)) } } }
            item { Big("+ استلمت", { form = "in" }) }
            if (!settled) { item { Big("صرفت منها", { form = "spend" }, tonal = true) }; item { Big("سلّمتها / رجّعتها", { form = "return" }, tonal = true) }; item { Big("سحبت منها لنفسي", { form = "borrow" }, tonal = true) } }
            if (st.borrowed > 0.5) item { Big("رجّعت اللي سحبته", { form = "refill" }) }
            item { Big("تعديل / حذف", { form = "edit" }, tonal = true) }
            item { Text("سجل الأمانة", style = MaterialTheme.typography.titleMedium) }
            val h = env.txsOf(str(cur["id"])); if (h.isEmpty()) item { Note("لسه مفيش حركات.") } else items(h, key = { str(it["id"]) }) { Tile(txLine(it)) }
        }
    }
    val aside = "معايا، مش في أي حساب"
    when (form) {
        "new" -> FormDialog("أمانة جديدة", listOf(F("name", "اسم الأمانة"), F("owner", "صاحب المال"), F("purpose", "الغرض أو المشروع"), F("amt", "المبلغ المستلم (اختياري)", "num"),
            F("acc", "الفلوس دي فين دلوقتي؟", "select", accOpts(env, null, aside), show = { numOf(it["amt"] ?: "") > 0 })), mapOf("name" to "", "owner" to "", "purpose" to "", "amt" to "", "acc" to ""),
            validate = { v -> if ((v["name"] ?: "").isBlank()) "اكتب اسم الأمانة" else null }, onDismiss = { form = null }) { v ->
            val r = Actions.newTrust(env.repo.newItemId("trusts"), v["name"]!!, v["owner"] ?: "", v["purpose"] ?: "", numOf(v["amt"] ?: ""), v["acc"] ?: "", ts); env.repo.saveItem("trusts", r.item, r.tx) }
        "edit" -> cur?.let { c -> FormDialog("تعديل أمانة", listOf(F("name", "اسم الأمانة"), F("owner", "صاحب المال"), F("purpose", "الغرض"), F("closed", "الحالة", "select", listOf("0" to "نشطة", "1" to "مقفولة"))),
            mapOf("name" to str(c["name"]), "owner" to str(c["owner"]), "purpose" to str(c["purpose"]), "closed" to if (c["closed"] == true) "1" else "0"),
            validate = { v -> if ((v["name"] ?: "").isBlank()) "اكتب اسم الأمانة" else null },
            onDelete = { if (env.txsOf(str(c["id"])).isNotEmpty()) throw IllegalStateException("الأمانة عليها حركات. اقفلها بدل ما تمسحها."); env.repo.deleteItem("trusts", str(c["id"])) }, onDismiss = { form = null }) { v ->
            val m = LinkedHashMap(c); m["name"] = v["name"]!!.trim(); m["owner"] = (v["owner"] ?: "").trim(); m["purpose"] = (v["purpose"] ?: "").trim(); m["closed"] = v["closed"] == "1"; env.repo.saveItem("trusts", m) } }
        "in", "spend", "return", "borrow", "refill" -> cur?.let { c -> val mode = form!!; val st = env.trustStats(c)
            val titles = mapOf("in" to "استلام مبلغ للأمانة", "spend" to "صرف من الأمانة في غرضها", "return" to "تسليم / رد لصاحبها", "borrow" to "سحبت من الأمانة لنفسي", "refill" to "رجّعت اللي سحبته للأمانة")
            val loc = accOpts(env, null, aside)
            FormDialog(titles[mode]!! + " · " + str(c["name"]), listOf(F("h1", "", "hint", show = { mode == "borrow" || mode == "refill" }, text = { if (mode == "borrow") "السحب مش بيقلل اللي عليك للأمانة. هتفضل مديون لها بالمبلغ ده لحد ما ترجّعه." else "متبقي عليك ترجّع ${fmt(st.borrowed)} جنيه للأمانة." }),
                F("amt", "المبلغ (جنيه)", "num"), F("acc", if (mode == "in" || mode == "refill") "الفلوس بقت فين؟" else "الفلوس كانت فين؟", "select", loc),
                F("to", "اتحطت فين؟", "select", listOf("" to "صرفتها (مش داخلة في أي حساب)") + env.egpAccs.map { it.id to it.name }, show = { mode == "borrow" }),
                F("from", "رجّعتها منين؟", "select", listOf("" to "من جيبي من غير حساب") + env.egpAccs.map { it.id to it.name }, show = { mode == "refill" }), F("note", "ملاحظة")),
                mapOf("amt" to "", "acc" to "", "to" to "", "from" to "", "note" to ""), saveLabel = "سجّل", validate = { v -> Actions.trustTxError(st, mode, numOf(v["amt"] ?: "")) }, onDismiss = { form = null }) { v ->
                env.repo.saveItem("trusts", null, Actions.trustTx(str(c["id"]), mode, numOf(v["amt"]!!), v["acc"] ?: "", v["to"] ?: "", v["from"] ?: "", v["note"] ?: "", ts).tx) } }
    }
}

// ============================ الجمعيات ============================
@Composable fun JamsScreen(env: Env, onBack: () -> Unit) {
    val jams by env.repo.jamItems.collectAsStateWithLifecycle(initialValue = emptyList())
    var open by remember { mutableStateOf<String?>(null) }; var form by remember { mutableStateOf<String?>(null) }; var inst by remember { mutableIntStateOf(0) }
    var showOld by remember { mutableStateOf(false) }
    val cur = jams.firstOrNull { it["id"] == open }; if (open != null && cur == null) open = null
    val ts = tsOf(today()); val now = LocalDate.now()
    if (cur == null) {
        Page("الجمعيات", onBack) {
            if (jams.isNotEmpty()) item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) {
                Kv("دفعت", money(jams.sumOf { Items.jamStats(it, env.txs).paid })); Kv("فاضل أدفع", money(jams.sumOf { Items.jamStats(it, env.txs).leftToPay })); Kv("عدد الجمعيات", "${jams.size}") } } }
            if (jams.isEmpty()) item { Note("مفيش جمعيات. ضيف جمعيتك: القسط الشهري، عدد الشهور، وشهر قبضك.") }
            val actJ = jams.filter { !Items.jamFinished(it, env.txs) }
            val (finJ, finJOld) = archSplit(jams.filter { Items.jamFinished(it, env.txs) }, now) { Items.closedAt(env.txs, str(it["id"])) }
            items(actJ, key = { str(it["id"]) }) { j -> val st = Items.jamStats(j, env.txs)
                Tile(str(j["name"]), "دفعت ${st.np} من ${num(j["months"]).toInt()} · " + (if (st.received) "قبضت" else "هتقبض ${fmt(st.payout)} ج يوم ${Items.jamPayoutDate(j)}"), "${fmt(num(j["monthly"]))} / شهر") { open = str(j["id"]) } }
            archiveBlock("أرشيف الجمعيات", finJ, finJOld, showOld, { showOld = !showOld }) { j -> val st = Items.jamStats(j, env.txs)
                val closed = Items.closedAt(env.txs, str(j["id"]))
                Tile(str(j["name"]) + " (خلصت)", "دفعت ${fmt(st.paid)} · قبضت ${fmt(st.got)}" + (if (closed.length >= 10) " · قفل ${closed.take(10)}" else ""), money(0.0)) { open = str(j["id"]) } }
            item { Note("قبل ما تقبض، اللي دفعته بيتحسب أصل ليك. وبعد ما تقبض، باقي الأقساط بتتحسب التزام عليك.") }
            item { Big("+ جمعية جديدة", { form = "new" }) }
        }
    } else {
        val st = Items.jamStats(cur, env.txs); val months = num(cur["months"]).toInt()
        Page(str(cur["name"]), { open = null }) {
            item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Kv("دفعت", money(st.paid)); Kv("فاضل أدفع", money(st.leftToPay)); Kv("القسط", money(num(cur["monthly"]))); Prog(pctOf(st.np.toDouble(), months.toDouble())); Note("${st.np} من $months قسط") } } }
            item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                if (st.received) { Kv("قبضت", money(st.got)); Note("باقي عليك ${fmt(st.leftToPay)} ج أقساط لحد آخر الجمعية.") }
                else { Kv("هتقبض", money(st.payout)); Kv("يوم", Items.jamPayoutDate(cur).toString()) } } } }
            if (!st.received) item { Big("استلمت الجمعية", { form = "get" }) }
            item { Text("جدول الأقساط (دوس على القسط علشان تسجله)", style = MaterialTheme.typography.titleMedium) }
            items((1..months).toList(), key = { it }) { i -> val dt = Items.jamDate(cur, i); val paid = i in st.paidIdx; val late = !paid && dt.isBefore(now)
                Tile("قسط شهر $i · ${fmt(num(cur["monthly"]))} ج", dt.toString() + (if (i == num(cur["myTurn"]).toInt()) " · شهر قبضك" else ""), if (paid) "✓ مدفوع" else if (late) "متأخر" else "جاي") { inst = i; form = if (paid) "unpay" else "pay" } }
            item { Big("تعديل / حذف", { form = "edit" }, tonal = true) }
        }
    }
    fun fields() = listOf(F("name", "اسم الجمعية"), F("monthly", "القسط الشهري (جنيه)", "num"), F("months", "عدد الشهور (يعني عدد الأقساط)", "num"), F("start", "أول شهر في الجمعية", "month"), F("payDay", "بتدفع يوم كام في الشهر؟", "num"),
        F("myTurn", "دورك في الشهر رقم كام؟ (شهر القبض)", "num"), F("payoutDay", "بتقبض يوم كام في الشهر؟", "num"), F("payout", "المبلغ اللي هتقبضه (فاضي = القسط × الشهور)", "num"), F("note", "ملاحظة"))
    fun check(v: Map<String, String>) = Actions.jamError(v["name"] ?: "", numOf(v["monthly"] ?: ""), numOf(v["months"] ?: ""), v["start"] ?: "", numOf(v["myTurn"] ?: ""))
    when (form) {
        "new" -> FormDialog("جمعية جديدة", fields(), mapOf("name" to "", "monthly" to "", "months" to "", "start" to now.toString().take(7), "payDay" to "5", "myTurn" to "", "payoutDay" to "5", "payout" to "", "note" to ""), validate = ::check, onDismiss = { form = null }) { v ->
            env.repo.saveItem("jams", Actions.jamItem(env.repo.newItemId("jams"), v["name"]!!, numOf(v["monthly"]!!), numOf(v["months"]!!), v["start"]!!, numOf(v["payDay"] ?: ""), numOf(v["myTurn"]!!), numOf(v["payoutDay"] ?: ""), numOf(v["payout"] ?: ""), v["note"] ?: "")) }
        "edit" -> cur?.let { c -> FormDialog("تعديل جمعية", fields(), mapOf("name" to str(c["name"]), "monthly" to str(c["monthly"]).removeSuffix(".0"), "months" to str(c["months"]).removeSuffix(".0"), "start" to str(c["start"]), "payDay" to str(c["payDay"]).removeSuffix(".0"),
            "myTurn" to str(c["myTurn"]).removeSuffix(".0"), "payoutDay" to str(c["payoutDay"]).removeSuffix(".0"), "payout" to (if (num(c["payout"]) > 0) str(c["payout"]).removeSuffix(".0") else ""), "note" to str(c["note"])), validate = ::check,
            onDelete = { if (env.txsOf(str(c["id"])).isNotEmpty()) throw IllegalStateException("الجمعية عليها حركات. امسح الحركات الأول."); env.repo.deleteItem("jams", str(c["id"])) }, onDismiss = { form = null }) { v ->
            val m = LinkedHashMap(c); m.putAll(Actions.jamItem(null, v["name"]!!, numOf(v["monthly"]!!), numOf(v["months"]!!), v["start"]!!, numOf(v["payDay"] ?: ""), numOf(v["myTurn"]!!), numOf(v["payoutDay"] ?: ""), numOf(v["payout"] ?: ""), v["note"] ?: "")); env.repo.saveItem("jams", m) } }
        "pay" -> cur?.let { c -> FormDialog("قسط شهر $inst · ${str(c["name"])}", listOf(F("amt", "المبلغ (جنيه)", "num"), F("acc", "خرج من حساب", "select", accOpts(env, null))), mapOf("amt" to str(c["monthly"]).removeSuffix(".0"), "acc" to (env.egpAccs.firstOrNull()?.id ?: "")), saveLabel = "سجّل القسط",
            validate = { v -> if (numOf(v["amt"] ?: "") <= 0) "اكتب المبلغ" else if ((v["acc"] ?: "").isEmpty()) "ضيف حساب بالجنيه الأول" else null }, onDismiss = { form = null }) { v ->
            env.repo.saveItem("jams", null, Actions.jamPay(str(c["id"]), inst, numOf(v["amt"]!!), v["acc"]!!, ts).tx) } }
        "unpay" -> cur?.let { c -> FormDialog("قسط شهر $inst مدفوع", listOf(F("h", "", "hint", text = { "تقدر تلغي تسجيل القسط ده لو سجّلته بالغلط." })), emptyMap(), saveLabel = "تمام", onDelete = { env.repo.jamUnpay(str(c["id"]), inst) }, deleteLabel = "إلغاء تسجيل القسط", onDismiss = { form = null }) { } }
        "get" -> cur?.let { c -> FormDialog("استلمت الجمعية · ${str(c["name"])}", listOf(F("amt", "المبلغ اللي استلمته (جنيه)", "num"), F("acc", "دخل على حساب", "select", accOpts(env, null))), mapOf("amt" to str(Items.jamStats(c, env.txs).payout).removeSuffix(".0"), "acc" to (env.egpAccs.firstOrNull()?.id ?: "")), saveLabel = "سجّل القبض",
            validate = { v -> if (numOf(v["amt"] ?: "") <= 0) "اكتب المبلغ" else if ((v["acc"] ?: "").isEmpty()) "ضيف حساب بالجنيه الأول" else null }, onDismiss = { form = null }) { v ->
            env.repo.saveItem("jams", null, Actions.jamGet(str(c["id"]), numOf(v["amt"]!!), v["acc"]!!, ts).tx) } }
    }
}

// ============================ الأقساط والفواتير ============================
@Composable fun BillsScreen(env: Env, onBack: () -> Unit) {
    val bills by env.repo.billItems.collectAsStateWithLifecycle(initialValue = emptyList())
    var form by remember { mutableStateOf<String?>(null) }; var sel by remember { mutableStateOf<String?>(null) }
    val cur = bills.firstOrNull { it["id"] == sel }; val now = LocalDate.now(); val ts = tsOf(today())
    var showOld by remember { mutableStateOf(false) }
    val actB = bills.filter { Items.billNext(it, env.txs, now) != null }
    val (finB, finBOld) = archSplit(bills.filter { Items.billNext(it, env.txs, now) == null }, now) { Items.billClosedAt(it, env.txs) }
    Page("الأقساط والفواتير", onBack) {
        if (bills.isEmpty()) item { Note("مفيش أقساط. ضيف قسط أو فاتورة شهرية وهنفكرك بالميعاد.") }
        items(actB, key = { str(it["id"]) }) { b -> val n = Items.billNext(b, env.txs, now)
            Card(Modifier.fillMaxWidth()) { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Text(str(b["name"]), style = MaterialTheme.typography.titleMedium)
                Note("كل شهر يوم ${num(b["day"]).toInt()} · ${fmt(num(b["amt"]))} ج" + (if (num(b["months"]) > 0) " · ${num(b["months"]).toInt()} شهر" else "") + " · " + (n?.let { dayLabel(it.date, now) } ?: "خلّصت"))
                androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    if (n != null) Button({ sel = str(b["id"]); form = "pay" }) { Text("دفعت") }; OutlinedButton({ sel = str(b["id"]); form = "edit" }) { Text("تعديل") } } } } }
        archiveBlock("أرشيف الأقساط", finB, finBOld, showOld, { showOld = !showOld }) { b ->
            val closed = Items.billClosedAt(b, env.txs)
            Tile(str(b["name"]) + " (خلصت)", "${fmt(num(b["amt"]))} ج · يوم ${num(b["day"]).toInt()} كل شهر" + (if (num(b["months"]) > 0) " · ${num(b["months"]).toInt()} شهر" else "") + (if (closed.length >= 10) " · قفل ${closed.take(10)}" else ""), money(0.0)) { sel = str(b["id"]); form = "edit" } }
        item { Note("لما تدوس \"دفعت\" بيتسجل مصروف تلقائي في بند القسط، وبيتحسب الشهر ده مدفوع.") }
        item { Big("+ قسط أو فاتورة جديدة", { sel = null; form = "new" }) }
    }
    fun fields() = listOf(F("name", "الاسم"), F("amt", "المبلغ الشهري (جنيه)", "num"), F("day", "يوم الاستحقاق في الشهر", "num"), F("months", "عدد الشهور (فاضي لو مفتوح)", "num"), F("start", "أول شهر", "month"), F("cat", "يتسجل في بند", "select", env.outCats().map { it to it }))
    fun check(v: Map<String, String>) = if ((v["name"] ?: "").isBlank()) "اكتب الاسم" else if (numOf(v["amt"] ?: "") <= 0) "اكتب المبلغ" else if (!isMonth(v["start"] ?: "")) "اكتب أول شهر بصيغة 2026-12" else null
    when (form) {
        "new" -> FormDialog("قسط أو فاتورة جديدة", fields(), mapOf("name" to "", "amt" to "", "day" to "1", "months" to "", "start" to now.toString().take(7), "cat" to (env.outCats().firstOrNull { it == "أقساط" } ?: env.outCats().firstOrNull() ?: "")), validate = ::check, onDismiss = { form = null }) { v ->
            env.repo.saveItem("bills", Actions.billItem(env.repo.newItemId("bills"), v["name"]!!, numOf(v["amt"]!!), numOf(v["day"] ?: ""), numOf(v["months"] ?: ""), v["start"]!!, v["cat"] ?: "")) }
        "edit" -> cur?.let { c -> FormDialog("تعديل", fields(), mapOf("name" to str(c["name"]), "amt" to str(c["amt"]).removeSuffix(".0"), "day" to str(c["day"]).removeSuffix(".0"), "months" to (if (num(c["months"]) > 0) str(c["months"]).removeSuffix(".0") else ""), "start" to str(c["start"]), "cat" to str(c["cat"])),
            validate = ::check, onDelete = { env.repo.deleteItem("bills", str(c["id"])) }, onDismiss = { form = null }) { v ->
            val m = LinkedHashMap(c); m.putAll(Actions.billItem(null, v["name"]!!, numOf(v["amt"]!!), numOf(v["day"] ?: ""), numOf(v["months"] ?: ""), v["start"]!!, v["cat"] ?: "")); env.repo.saveItem("bills", m) } }
        "pay" -> cur?.let { c -> val n = Items.billNext(c, env.txs, now) ?: return@let
            FormDialog("${str(c["name"])} · شهر ${n.mk}", listOf(F("amt", "المبلغ (جنيه)", "num"), F("acc", "خرج من حساب", "select", accOpts(env, null))), mapOf("amt" to str(c["amt"]).removeSuffix(".0"), "acc" to (env.egpAccs.firstOrNull()?.id ?: "")), saveLabel = "دفعت",
                validate = { v -> if (numOf(v["amt"] ?: "") <= 0) "اكتب المبلغ" else if ((v["acc"] ?: "").isEmpty()) "ضيف حساب بالجنيه الأول" else null }, onDismiss = { form = null }) { v ->
                env.repo.saveItem("bills", null, Actions.billPay(c, n.mk, numOf(v["amt"]!!), v["acc"]!!, ts).tx) } }
    }
}
fun dayLabel(d: LocalDate, today: LocalDate): String { val n = java.time.temporal.ChronoUnit.DAYS.between(today, d).toInt(); return if (n < 0) "متأخر ${-n} يوم" else if (n == 0) "النهارده" else if (n == 1) "بكرة" else "بعد $n يوم" }

// ============================ الأهداف ============================
@Composable fun GoalsScreen(env: Env, onBack: () -> Unit) {
    val goals by env.repo.goalItems.collectAsStateWithLifecycle(initialValue = emptyList())
    var form by remember { mutableStateOf<String?>(null) }; var sel by remember { mutableStateOf<String?>(null) }
    val cur = goals.firstOrNull { it["id"] == sel }; val now = LocalDate.now(); val ts = tsOf(today())
    var showOld by remember { mutableStateOf(false) }
    val actG = goals.filter { Items.goalStats(it, now).left > 0.5 }
    val (finG, finGOld) = archSplit(goals.filter { Items.goalStats(it, now).left <= 0.5 }, now) { Items.goalClosedAt(it) }
    Page("أهداف الادخار", onBack) {
        if (goals.isEmpty()) item { Note("مفيش أهداف. اكتب هدف (لابتوب، سفر، طوارئ) والمبلغ والتاريخ.") }
        items(actG, key = { str(it["id"]) }) { g -> val st = Items.goalStats(g, now)
            Card(Modifier.fillMaxWidth()) { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Kv(str(g["name"]), "${fmt(st.saved)} / ${fmt(num(g["target"]))}"); Prog(pctOf(st.saved, num(g["target"])))
                Note(if (st.left <= 0) "وصلت للهدف" else "فاضل ${fmt(st.left)} ج" + (st.needPerMonth?.let { " · محتاج توفر ${fmt(it)} ج في الشهر لحد ${g["deadline"]}" } ?: ""))
                androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Button({ sel = str(g["id"]); form = "add" }) { Text("+ ضيف مبلغ") }; OutlinedButton({ sel = str(g["id"]); form = "edit" }) { Text("تعديل") } } } } }
        archiveBlock("أرشيف الأهداف", finG, finGOld, showOld, { showOld = !showOld }) { g ->
            val st = Items.goalStats(g, now); val closed = Items.goalClosedAt(g)
            Tile(str(g["name"]) + " (اتحقق)", "${fmt(st.saved)} من ${fmt(num(g["target"]))}" + (if (closed.length >= 10) " · قفل ${closed.take(10)}" else ""), money(st.saved)) { sel = str(g["id"]); form = "edit" } }
        item { Note("المبالغ اللي بتضيفها للهدف تخصيص على الورق، والفلوس نفسها فاضلة في حساباتك. فمفيش حاجة بتتخصم من أرصدتك.") }
        item { Big("+ هدف جديد", { sel = null; form = "new" }) }
    }
    fun check(v: Map<String, String>) = if ((v["name"] ?: "").isBlank()) "اكتب اسم الهدف" else if (numOf(v["target"] ?: "") <= 0) "اكتب المبلغ" else if ((v["deadline"] ?: "").isNotEmpty() && !isDate(v["deadline"]!!)) "التاريخ لازم يبقى 2027-06-30" else null
    val f = listOf(F("name", "اسم الهدف"), F("target", "المبلغ المطلوب (جنيه)", "num"), F("deadline", "تاريخ الهدف (اختياري)", "date"))
    when (form) {
        "new" -> FormDialog("هدف جديد", f, mapOf("name" to "", "target" to "", "deadline" to ""), validate = ::check, onDismiss = { form = null }) { v -> env.repo.saveItem("goals", Actions.newGoal(env.repo.newItemId("goals"), v["name"]!!, numOf(v["target"]!!), v["deadline"] ?: "")) }
        "edit" -> cur?.let { c -> FormDialog("تعديل هدف", f, mapOf("name" to str(c["name"]), "target" to str(c["target"]).removeSuffix(".0"), "deadline" to str(c["deadline"])), validate = ::check, onDelete = { env.repo.deleteItem("goals", str(c["id"])) }, onDismiss = { form = null }) { v ->
            val m = LinkedHashMap(c); m["name"] = v["name"]!!.trim(); m["target"] = numOf(v["target"]!!); m["deadline"] = v["deadline"] ?: ""; env.repo.saveItem("goals", m) } }
        "add" -> cur?.let { c -> FormDialog("ضيف مبلغ لـ ${str(c["name"])}", listOf(F("amt", "المبلغ (جنيه). اكتب سالب لو عايز تنقص.", "num"), F("note", "ملاحظة")), mapOf("amt" to "", "note" to ""), validate = { v -> if (numOf(v["amt"] ?: "") == 0.0) "اكتب المبلغ" else null }, onDismiss = { form = null }) { v ->
            env.repo.saveItem("goals", Actions.goalAdd(c, numOf(v["amt"]!!), v["note"] ?: "", ts)) } }
    }
}

// ============================ الاستثمار ============================
@Composable fun InvestScreen(env: Env, onBack: () -> Unit, onPrices: () -> Unit) {
    val invs by env.repo.invItems.collectAsStateWithLifecycle(initialValue = emptyList())
    var form by remember { mutableStateOf<String?>(null) }; var sel by remember { mutableStateOf<String?>(null) }
    val cur = invs.firstOrNull { it["id"] == sel }; val ts = tsOf(today())
    val act = invs.filter { it["sold"] != true }; val sold = invs.filter { it["sold"] == true }
    var showOld by remember { mutableStateOf(false) }
    val (soldNew, soldOld) = archSplit(sold, LocalDate.now()) { Items.closedAt(env.txs, str(it["id"])).ifEmpty { str(it["vts"]) } }
    val cost = act.sumOf { num(it["cost"]) }; val value = Items.invValue(invs)
    val kinds = listOf("cert" to "شهادة / وديعة", "stock" to "أسهم", "gold" to "ذهب", "re" to "عقار", "biz" to "مشروع", "other" to "أخرى")
    var cmpAmt by remember { mutableStateOf("10000") }; var cmpMo by remember { mutableStateOf("12") }; var cmpInf by remember { mutableStateOf("") }; var cmpRates by remember { mutableStateOf(listOf("", "", "0")) }
    Page("الاستثمار", onBack) {
        item { Big("الأسعار (ذهب وعملات)", onPrices, tonal = true) }
        item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            Text("توزيع أصولك", style = MaterialTheme.typography.titleMedium)
            val byType = env.ledger.accounts.filter { !it.archived }.groupBy { it.type }.mapValues { e -> e.value.sumOf { env.ledger.valueEgp(it) } }.filter { it.value > 0.5 }
            val total = byType.values.sum() + value + maxOf(0.0, env.ledger.owedToMe())
            val names = mapOf(AccountType.CASH to "كاش", AccountType.BANK to "بنوك", AccountType.WALLET to "محافظ", AccountType.GOLD to "ذهب", AccountType.FX to "عملات", AccountType.WITHP to "لدى الغير", AccountType.OTHER to "أخرى")
            if (total <= 0) Note("ضيف حساباتك علشان يظهر التوزيع.") else {
                byType.entries.sortedByDescending { it.value }.forEach { (t, v) -> Kv("${names[t]} (${Math.round(v / total * 100)}%)", money(v)); Prog(v / total) }
                if (value > 0) { Kv("استثمارات مسجلة (${Math.round(value / total * 100)}%)", money(value)); Prog(value / total) } } } } }
        item { Text("استثماراتك" + if (act.isNotEmpty()) " · ${fmt(value)} ج (${if (value >= cost) "+" else ""}${fmt(value - cost)})" else "", style = MaterialTheme.typography.titleMedium) }
        if (act.isEmpty()) item { Note("مفيش استثمارات مسجلة. سجّل شهادة أو سهم أو أي حاجة اشتريتها علشان تتابع ربحها أو خسارتها.") }
        items(act, key = { str(it["id"]) }) { i -> val pl = num(i["value"]) - num(i["cost"])
            Tile(str(i["name"]), "اشتريت بـ ${fmt(num(i["cost"]))} · القيمة الحالية ${fmt(num(i["value"]))}", (if (pl >= 0) "+" else "") + fmt(pl) + " (${Math.round(pctOf(Math.abs(pl), num(i["cost"])) * 100)}%)") { sel = str(i["id"]); form = "edit" } }
        item { Big("+ استثمار جديد", { sel = null; form = "new" }) }
        archiveBlock("أرشيف الاستثمارات (اتباعت)", soldNew, soldOld, showOld, { showOld = !showOld }) { i -> Tile(str(i["name"]), "اشتريت بـ ${fmt(num(i["cost"]))}", "اتباع بـ ${fmt(num(i["proceeds"]))}") { sel = str(i["id"]); form = "edit" } }
        item { Text("قارن بين البدائل", style = MaterialTheme.typography.titleMedium) }
        item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(cmpAmt, { cmpAmt = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("المبلغ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(cmpMo, { cmpMo = it.filter { c -> c.isDigit() } }, label = { Text("عدد الشهور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(cmpInf, { cmpInf = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("التضخم المتوقع % (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val amt = numOf(cmpAmt); val mo = numOf(cmpMo).let { if (it > 0) it else 12.0 }; val inf = numOf(cmpInf)
            listOf("شهادة أو وديعة بنكية" to "مقيّدة لحد الاستحقاق", "ذهب" to "سهل البيع، السعر بيتقلب", "كاش في البيت" to "فورية، التضخم بياكل قيمته").forEachIndexed { k, (n, liq) ->
                OutlinedTextField(cmpRates[k], { x -> cmpRates = cmpRates.toMutableList().also { it[k] = x.filter { c -> c.isDigit() || c == '.' } } }, label = { Text("$n: العائد المتوقع في السنة %") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (cmpRates[k].isNotBlank()) { val fv = amt * Math.pow(1 + numOf(cmpRates[k]) / 100, mo / 12); Kv("القيمة بعد ${mo.toInt()} شهر", money(fv)); Kv("الربح", money(fv - amt)); if (inf > 0) Kv("بقيمة النهارده (بعد التضخم)", money(fv / Math.pow(1 + inf / 100, mo / 12))) }
                Note("السيولة: $liq") }
            Note("النسب اللي بتكتبها افتراضات منك، مش أرقام مضمونة. اتأكد من العائد الحالي من البنك أو مصدر موثوق قبل ما تقرر. ده مش نصيحة استثمارية.") } } }
    }
    val f = listOf(F("name", "الاسم"), F("kind", "النوع", "select", kinds), F("cost", "اشتريته بكام (جنيه)", "num"), F("value", "قيمته الحالية (جنيه)", "num"))
    when (form) {
        "new" -> FormDialog("استثمار جديد", f + F("acc", "اتخصم من حساب", "select", accOpts(env, null, "من غير ما يأثر على حساب")), mapOf("name" to "", "kind" to "cert", "cost" to "", "value" to "", "acc" to ""),
            validate = { v -> if ((v["name"] ?: "").isBlank()) "اكتب الاسم" else if (numOf(v["cost"] ?: "") <= 0) "اكتب سعر الشراء" else null }, onDismiss = { form = null }) { v ->
            val r = Actions.newInv(env.repo.newItemId("invs"), v["name"]!!, v["kind"] ?: "other", numOf(v["cost"]!!), numOf(v["value"] ?: ""), v["acc"] ?: "", ts); env.repo.saveItem("invs", r.item, r.tx) }
        "edit" -> cur?.let { c -> FormDialog("تعديل استثمار", f + listOf(F("sold", "الحالة", "select", listOf("0" to "لسه معايا", "1" to "اتباع")), F("proceeds", "اتباع بكام (جنيه)", "num", show = { it["sold"] == "1" }),
            F("pacc", "دخل على حساب", "select", accOpts(env, null), show = { it["sold"] == "1" })),
            mapOf("name" to str(c["name"]), "kind" to str(c["kind"]).ifEmpty { "other" }, "cost" to str(c["cost"]).removeSuffix(".0"), "value" to str(c["value"]).removeSuffix(".0"), "sold" to "0", "proceeds" to "", "pacc" to (env.egpAccs.firstOrNull()?.id ?: "")),
            validate = { v -> if ((v["name"] ?: "").isBlank()) "اكتب الاسم" else if (numOf(v["cost"] ?: "") <= 0) "اكتب سعر الشراء" else if (v["sold"] == "1" && numOf(v["proceeds"] ?: "") <= 0) "اكتب سعر البيع" else if (v["sold"] == "1" && (v["pacc"] ?: "").isEmpty()) "اختار الحساب اللي دخل عليه المبلغ" else null },
            onDelete = { env.repo.deleteItem("invs", str(c["id"])) }, deleteLabel = "حذف الاستثمار وحركاته", onDismiss = { form = null }) { v ->
            val m = Actions.editInv(c, v["name"]!!, v["kind"] ?: "other", numOf(v["cost"]!!), numOf(v["value"] ?: ""), ts)
            if (v["sold"] == "1") { val r = Actions.sellInv(m, numOf(v["proceeds"]!!), v["pacc"]!!, ts); env.repo.saveItem("invs", r.item, r.tx) } else env.repo.saveItem("invs", m) } }
    }
}

// ============================ الأسعار ============================
@Composable fun PricesScreen(env: Env, onBack: () -> Unit) {
    val info by env.repo.ratesInfo.collectAsStateWithLifecycle(initialValue = emptyMap<String, Double>() to "")
    val (r, src) = info; var edit by remember { mutableStateOf(false) }
    val book = Rates(r.filterKeys { it != "ts" }, (r["ts"] ?: 0.0).toLong(), src); val age = book.ageDays(System.currentTimeMillis())
    Page("الأسعار", onBack) {
        if (age == null || age >= 2) item { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) { Text(if (age == null) "لسه ما حدّدتش الأسعار." else "الأسعار اتحدّثت من $age يوم.", Modifier.padding(16.dp)) } }
        item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            Text("ذهب (جنيه للجرام)", style = MaterialTheme.typography.titleMedium)
            fun g(k: Int) = book.unitRate("g", k).let { if (it > 0) "${fmt(it)} ج" else "—" }
            Kv("عيار 24", g(24)); Kv("عيار 21", g(21)); Kv("عيار 18", g(18)); Kv("الجنيه الذهب (8 جم عيار 21)", book.unitRate("g", 21).let { if (it > 0) "${fmt(it * 8)} ج" else "—" }) } } }
        item { Card { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            Text("العملات (جنيه لكل وحدة)", style = MaterialTheme.typography.titleMedium)
            listOf("usd" to "دولار", "eur" to "يورو", "sar" to "ريال سعودي").forEach { (k, n) -> Kv(n, (r[k] ?: 0.0).let { if (it > 0) "${fmt(it)} ج" else "—" }) } } } }
        item { Note(if (book.ts > 0) "آخر تحديث: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(book.ts))}" + (if (src.isNotEmpty()) " · المصدر: $src" else "") else "") }
        item { Big("تعديل الأسعار يدويًا", { edit = true }) }
        item { Note("الأسعار دي مرجعية ومش سعر تنفيذ مضمون عند الصايغ أو البنك. الحركات القديمة بتحتفظ بسعرها وقت التسجيل. التحديث الأوتوماتيك من الإنترنت لسه مش متفعّل في الإصدار ده، فالأسعار بتتكتب يدويًا.") }
    }
    if (edit) { val keys = listOf("gold24" to "جرام الذهب عيار 24", "gold21" to "جرام الذهب عيار 21", "gold18" to "جرام الذهب عيار 18", "usd" to "الدولار", "eur" to "اليورو", "sar" to "الريال السعودي")
        FormDialog("تعديل الأسعار", listOf(F("h", "", "hint", text = { "اكتب سعر الجرام بالجنيه. لو كتبت عيار واحد بس، التطبيق بيحسب الباقي منه تقريبًا." })) + keys.map { F(it.first, it.second, "num") },
            keys.associate { (k, _) -> k to (r[k]?.let { fmt(it).replace(",", "") } ?: "") }, onDismiss = { edit = false }) { v -> env.repo.setRates(keys.associate { (k, _) -> k to numOf(v[k] ?: "") }.filter { it.value > 0 }) } }
}

package dev.masroofy.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.masroofy.app.Updater
import dev.masroofy.app.data.LocalBackup
import dev.masroofy.app.sync.SyncScheduler
import dev.masroofy.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

// ============================ الميزانيات ============================
@Composable fun BudgetsScreen(env: Env, onBack: () -> Unit) {
    var edit by remember { mutableStateOf(false) }; val ym = LocalDate.now().toString().take(7)
    val cats = env.outCats()
    Page("الميزانيات", onBack) {
        val rows = env.budgets.filter { it.value > 0 }
        if (rows.isEmpty()) item { Note("لسه ما حدّدتش ميزانيات. دوس \"تعديل\" وحدّد أقصى مبلغ لكل بند.") }
        items(rows.entries.toList(), key = { it.key }) { (c, b) -> val sp = Advisor.monthSpend(env.ledger.txs, c, ym); val r = sp / b
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Kv(c, "${fmt(sp)} / ${fmt(b)}", if (r >= 1) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified); Prog(r)
                Note(if (r >= 1) "عديت بـ ${fmt(sp - b)} جنيه" else "فاضل ${fmt(b - sp)} جنيه (${Math.round(r * 100)}%)" + (if (r >= .9) " · قربت توصل للحد" else "")) } } }
        val noBud = env.ledger.txs.filter { it.type == TxType.OUT && it.ts.startsWith(ym) && (env.budgets[it.cat] ?: 0.0) <= 0 }.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.egp } }.entries.sortedByDescending { it.value }.take(3)
        if (noBud.isNotEmpty()) item { Note("بنود بتصرف فيها من غير ميزانية: " + noBud.joinToString("، ") { "${it.key} (${fmt(it.value)})" }) }
        item { Big("تعديل الميزانيات", { edit = true }) }
        item { Note("هتتنبّه في صفحة التنبيهات لما توصل 70% و90% و100% من أي ميزانية.") }
    }
    if (edit) FormDialog("ميزانية شهرية لكل بند", listOf(F("h", "", "hint", text = { "اكتب أقصى مبلغ عايز تصرفه في البند ده الشهر. اتركه فاضي لو مفيش حد." })) + cats.mapIndexed { i, c -> F("b$i", c, "num") },
        cats.mapIndexed { i, c -> "b$i" to ((env.budgets[c] ?: 0.0).let { if (it > 0) it.toString().removeSuffix(".0") else "" }) }.toMap(), onDismiss = { edit = false }) { v ->
        cats.forEachIndexed { i, c -> env.repo.setBudget(c, numOf(v["b$i"] ?: "")) } }
}

// ============================ البنود (التصنيفات) ============================
@Composable fun CategoriesScreen(env: Env, onBack: () -> Unit) {
    var kind by remember { mutableStateOf("out") }; var add by remember { mutableStateOf(false) }; var del by remember { mutableStateOf<String?>(null) }
    val list = env.categories.filter { it.kind == kind }
    Page("بنود الدخل والمصروف", onBack) {
        item { Seg(listOf("out" to "بنود المصروف", "in" to "بنود الدخل"), kind) { kind = it } }
        items(list, key = { it.kind + it.name }) { c -> Tile(c.name, if (env.ledger.txs.any { it.cat == c.name }) "مستخدم في حركات" else "", "حذف") { del = c.name } }
        item { Big("+ بند جديد", { add = true }) }
        item { Note("حذف البند مش بيمسح الحركات اللي عليه؛ بتفضل بنفس الاسم.") }
    }
    if (add) FormDialog("بند جديد", listOf(F("name", "اسم البند")), mapOf("name" to ""), validate = { if ((it["name"] ?: "").isBlank()) "اكتب الاسم" else null }, onDismiss = { add = false }) { v -> env.repo.addCategory(kind, v["name"]!!) }
    del?.let { n -> FormDialog("حذف البند «$n»", listOf(F("h", "", "hint", text = { "هتتشال من القايمة بس. الحركات القديمة بتحتفظ باسمها." })), emptyMap(), saveLabel = "احذف", onDismiss = { del = null }) { env.repo.removeCategory(kind, n) } }
}

// ============================ التنبيهات والتقويم ============================
@Composable fun AlertsScreen(env: Env, onBack: () -> Unit, onCalendar: () -> Unit = {}) {
    val today = LocalDate.now(); val goals by env.repo.goalItems.collectAsStateWithLifecycle(initialValue = emptyList()); val trusts by env.repo.trustItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val jams by env.repo.jamItems.collectAsStateWithLifecycle(initialValue = emptyList()); val bills by env.repo.billItems.collectAsStateWithLifecycle(initialValue = emptyList()); val debts by env.repo.debtItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val up = Items.upcoming(7, jams, debts, bills, env.txs, today) { env.debtLeft(it) }
    val last = LocalBackup.list(env.act).firstOrNull()?.lastModified()?.let { ((System.currentTimeMillis() - it) / 86_400_000L).toInt() }
    val al = Advisor.alerts(env.ledger, up, goals, trusts, env.budgets, today, env.pending, last)
    Page("التنبيهات", onBack) {
        item { Big("التقويم الشهري", onCalendar, tonal = true) }
        if (al.isEmpty()) item { Note("مفيش تنبيهات دلوقتي. كل حاجة ماشية تمام.") }
        itemsIndexed(al) { _, a -> Tile(a.text, if (a.level == "bad") "عاجل" else if (a.level == "warn") "قريب" else "") }
        item { Note("هنا بتتجمّع المواعيد القريبة، وحدود الميزانيات (70% و90% و100%)، والأمانات اللي لازم تتردّ. وكمان بتوصلك إشعارات على الموبايل (من إعدادات التذكيرات).") }
    }
}

@Composable fun CalendarScreen(env: Env, onBack: () -> Unit) {
    var off by remember { mutableIntStateOf(0) }; val today = LocalDate.now(); val base = today.withDayOfMonth(1).plusMonths(off.toLong())
    val jams by env.repo.jamItems.collectAsStateWithLifecycle(initialValue = emptyList()); val bills by env.repo.billItems.collectAsStateWithLifecycle(initialValue = emptyList()); val debts by env.repo.debtItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val ev = Items.monthEvents(base.year, base.monthValue, jams, debts, bills, env.txs, today) { env.debtLeft(it) }.sortedBy { it.date }
    val ym = base.toString().take(7); val dayTx = env.ledger.txs.filter { it.ts.startsWith(ym) }.size
    Page("التقويم", onBack) {
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { TextButton({ off-- }) { Text("‹ أقدم") }; Text(ym, style = MaterialTheme.typography.titleLarge); TextButton({ off++ }) { Text("أحدث ›") } } }
        item { Note("$dayTx حركة مسجلة في الشهر ده · ${ev.size} موعد") }
        if (ev.isEmpty()) item { Note("مفيش مواعيد في الشهر ده.") }
        items(ev, key = { it.kind + it.id + it.date + it.sub }) { e -> Tile(e.title, "${e.date} · ${e.sub}", (if (e.sg > 0) "+" else "−") + fmt(e.amt)) }
    }
}

// ============================ الزكاة ============================
@Composable fun ZakatScreen(env: Env, onBack: () -> Unit, onPrices: () -> Unit = {}) {
    val l = env.ledger; val invs by env.repo.invItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val g24 = l.priceBook.unitRate("g", 24)
    fun by(t: AccountType) = l.accounts.filter { it.type == t }.sumOf { l.valueEgp(it) }
    val rows = listOf("الذهب" to by(AccountType.GOLD), "السيولة (كاش وبنك ومحافظ بعد خصم الأمانات)" to l.liquidMine(), "العملات الأجنبية" to by(AccountType.FX), "الاستثمارات" to Items.invValue(invs),
        "فلوس ليا عند الناس" to l.owedToMe(), "اللي دفعته في الجمعيات" to maxOf(0.0, l.jamsNet), "أصول أخرى" to by(AccountType.OTHER))
    val z = Items.zakat(rows.sumOf { it.second }, l.iOwe(), g24)
    Page("حاسبة الزكاة", onBack) {
        item { Big("تعديل أسعار الذهب والدولار", onPrices, tonal = true) }
        if (g24 <= 0) item { Note("حدّد سعر الذهب الأول من صفحة الأسعار علشان يتحسب النصاب.") }
        item { Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { rows.forEach { Kv(it.first, money(it.second)) }; Kv("ناقص: ديون عليك", "-" + money(z.debt)); Kv("الصافي", money(z.net)) } } }
        item { Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Kv("النصاب (85 جم ذهب عيار 24)", if (g24 > 0) money(z.nisab) else "—"); Note(if (g24 <= 0) "" else if (z.net >= z.nisab) "مالك وصل النصاب." else "مالك لسه ما وصلش النصاب.")
            Text(money(z.due), style = MaterialTheme.typography.headlineMedium); Note("الزكاة التقديرية (2.5%)") } } }
        item { Note("ده تقدير استرشادي من الأرقام المسجلة. التطبيق مش بيتابع مرور سنة هجرية على المال (الحول)، ولا يحسب الأصول اللي مش مسجلة. راجع جهة فتوى موثوقة قبل ما تخرج الزكاة. والأمانات مستبعدة لأنها مش ملكك.") }
    }
}

// ============================ المساعد المحلي ============================
@Composable fun AssistantScreen(env: Env, onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }; var chat by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    val today = LocalDate.now()
    fun ask(t: String) { if (t.isBlank()) return; chat = (chat + (t to Advisor.answer(t, env.ledger, env.outCats(), env.inCats(), env.budgets, today))).takeLast(8); q = "" }
    Page("المساعد المالي", onBack) {
        item { Note("بيحلل بياناتك على جهازك بس، ومفيش حاجة بتتبعت لأي جهة. ده مساعد بقواعد مش نموذج لغوي، فبيفهم أسئلة محددة.") }
        item { androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("رصيدي كام؟", "إيه أكتر بند صرفت فيه؟", "هل أنا ملتزم بالميزانية؟", "إيه اللي زاد عن الشهر اللي فات؟", "هيتبقى كام آخر الشهر؟", "صرفت كام النهارده؟").forEach { OutlinedButton({ ask(it) }, Modifier.fillMaxWidth()) { Text(it) } } } }
        item { OutlinedTextField(q, { q = it }, label = { Text("اسأل عن فلوسك...") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Big("اسأل", { ask(q) }, enabled = q.isNotBlank()) }
        items(chat.reversed(), key = { it.first + it.second.hashCode() }) { (qq, a) -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(qq, style = MaterialTheme.typography.titleMedium); Text(a) } } }
    }
}

// ============================ جرد الحسابات ============================
@Composable fun ReconScreen(env: Env, onBack: () -> Unit) {
    var sel by remember { mutableStateOf<String?>(null) }; val a = env.ledger.accounts.firstOrNull { it.id == sel }
    Page("جرد الحسابات", onBack) {
        item { Note("قارن الرصيد المسجل في التطبيق بالرصيد الفعلي في إيدك أو في البنك. لو فيه فرق بيتسجل كحركة \"فرق جرد\" علشان الرصيد يبقى مظبوط ويتعرف إيه اللي حصل.") }
        if (env.ledger.accounts.isEmpty()) item { Note("مفيش حسابات.") }
        items(env.ledger.accounts.filter { !it.archived }, key = { it.id }) { x -> Tile(x.name, "الرصيد المسجل", "${fmt(env.ledger.balance(x))} ${if (x.unit == "EGP") "ج" else x.unit}") { sel = x.id } }
    }
    a?.let { acc -> val rec = env.ledger.balance(acc)
        FormDialog("جرد: ${acc.name}", listOf(F("h", "", "hint", text = { "المسجل في التطبيق: ${fmt(rec)}" }), F("actual", "الرصيد الفعلي", "num")), mapOf("actual" to ""), saveLabel = "سجّل الفرق",
            validate = { v -> if ((v["actual"] ?: "").isBlank()) "اكتب الرصيد الفعلي" else null }, onDismiss = { sel = null }) { v ->
            val adj = Actions.recon(acc.id, rec, numOf(v["actual"]!!), env.ledger.rates(acc), tsOf(today())) ?: throw IllegalStateException("الرصيد مظبوط، مفيش فرق")
            env.repo.addRawTx(adj) } }
}

// ============================ سجل العمليات والمحذوفات ============================
@Composable fun AuditScreen(env: Env, onBack: () -> Unit) {
    val trash by env.repo.trashed.collectAsStateWithLifecycle(initialValue = emptyList()); val log by env.repo.audit.collectAsStateWithLifecycle(initialValue = emptyList())
    Page("سجل العمليات والمحذوفات", onBack) {
        item { Note("كل إضافة وتعديل وحذف بيتسجل هنا على الجهاز ده. الحركة المحذوفة بتتسترجع كنسخة جديدة.") }
        item { Text("سلة المحذوفات", style = MaterialTheme.typography.titleMedium) }
        if (trash.isEmpty()) item { Note("السلة فاضية") }
        items(trash, key = { str(it["id"]) }) { t -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(txLine(t)); OutlinedButton({ env.run("اتسترجعت الحركة (كنسخة جديدة)") { env.repo.restoreCopy(t) } }) { Text("استرجع") } } } }
        item { Text("السجل", style = MaterialTheme.typography.titleMedium) }
        items(log, key = { it.id }) { e -> Tile("${mapOf("create" to "إضافة", "delete" to "حذف", "save" to "حفظ", "update" to "تعديل", "import" to "استيراد", "restore" to "استعادة")[e.action] ?: e.action} · ${e.entity}", e.detail + " · " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(e.at))) }
    }
}

// ============================ الملفات الشخصية ============================
@Composable fun ProfilesScreen(env: Env, onBack: () -> Unit, onSwitched: () -> Unit) {
    val reg = env.app.reg; var tick by remember { mutableIntStateOf(0) }; var add by remember { mutableStateOf(false) }; var rename by remember { mutableStateOf<J?>(null) }
    val (list, gone) = remember(tick) { reg.profiles(env.app.owner) }
    Page("الملفات الشخصية", onBack) {
        items(list, key = { str(it["id"]) }) { p -> Tile(str(p["name"]) + if (p["id"] == reg.activePid) " (الحالي)" else "", if (p["id"] == "main") "الرئيسي" else "", if (p["id"] == reg.activePid) "تعديل الاسم" else "فتح") {
            if (p["id"] == reg.activePid) rename = p else { reg.activePid = str(p["id"]); onSwitched() } } }
        item { Big("+ ملف شخصي جديد (مثلًا لفرد من العيلة)", { add = true }) }
        item { Note("كل ملف ليه حساباته وحركاته وأماناته وجمعياته لوحده ومفيش حاجة بتتخلط، وبيتزامن مع الموقع لو الحساب مربوط. القفل بالرقم السري على مستوى التطبيق كله.") }
    }
    if (add) FormDialog("ملف شخصي جديد", listOf(F("name", "الاسم")), mapOf("name" to ""), validate = { if ((it["name"] ?: "").isBlank()) "اكتب الاسم" else null }, onDismiss = { add = false }) { v ->
        val id = java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        reg.setProfiles(env.app.owner, list + linkedMapOf<String, Any?>("id" to id, "name" to v["name"]!!.trim(), "pin" to null, "plen" to 0), gone); env.app.dbFor(id)
        if (env.app.isLinked) { env.app.local().enqueue("", "profiles"); SyncScheduler.kick(env.act, 1) }
        tick++; reg.activePid = id; onSwitched() }
    rename?.let { p -> FormDialog("تعديل الاسم", listOf(F("name", "الاسم")), mapOf("name" to str(p["name"])), validate = { if ((it["name"] ?: "").isBlank()) "اكتب الاسم" else null }, onDismiss = { rename = null }) { v ->
        reg.setProfiles(env.app.owner, list.map { if (it["id"] == p["id"]) LinkedHashMap(it).also { m -> m["name"] = v["name"]!!.trim() } else it }, gone)
        if (env.app.isLinked) { env.app.local().enqueue("", "profiles"); SyncScheduler.kick(env.act, 1) }; tick++ } }
}

// ============================ النسخ الاحتياطي ============================
@Composable fun BackupScreen(env: Env, onBack: () -> Unit, onRestoreFile: (String) -> Unit, onCloud: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }; val files = remember(tick) { LocalBackup.list(env.act) }; var msg by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) env.run("اتحفظت النسخة في المكان اللي اخترته") { withContext(Dispatchers.IO) { env.act.contentResolver.openOutputStream(uri)!!.use { it.write(LocalBackup.build(env.app).toByteArray(Charsets.UTF_8)) } } } }
    Page("النسخ الاحتياطي", onBack) {
        item { Note("النسخة بتشمل كل الملفات الشخصية بصيغة JSON بتفتحها نسخة الموقع كمان. بتتحفظ على جهازك وتقدر تصدّرها لأي مكان (درايف، ملفات...). والنسخ المشفّرة على السحابة بتتقرا من \"استيراد/استعادة\".") }
        item { Big("اعمل نسخة احتياطية دلوقتي", { env.run("اتحفظت: ") { val f = withContext(Dispatchers.IO) { LocalBackup.write(env.app, "manual") }; msg = f.name; tick++ } }) }
        item { Big("صدّر نسخة لمكان تختاره", { export.launch("masroofy-backup-" + java.time.LocalDate.now() + ".json") }, tonal = true) }
        item { Big("استيراد / استعادة (ملف أو سحابة)", onCloud, tonal = true) }
        if (msg.isNotEmpty()) item { Note("آخر نسخة: $msg") }
        item { Text("النسخ على الجهاز", style = MaterialTheme.typography.titleMedium) }
        if (files.isEmpty()) item { Note("لسه مفيش نسخ على الجهاز.") }
        items(files, key = { it.name }) { f -> Tile(f.name, java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(f.lastModified())) + " · ${f.length() / 1024} KB", "استعادة") { onRestoreFile(f.readText()) } }
        item { Note("الاستعادة بتدمج (مش بتمسح اللي عندك) وبتعمل نسخة أمان قبلها، وبتعرض لك معاينة بالأرصدة قبل ما تأكد.") }
    }
}

// ============================ تحديث التطبيق ============================
@Composable fun UpdateScreen(env: Env, onBack: () -> Unit) {
    var info by remember { mutableStateOf<Updater.Info?>(null) }; var msg by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    var permErr by remember { mutableStateOf("") }
    /* حالة التنزيل بتيجي من ApkUpdate نفسه، فبتفضل صح لو المستخدم خرج من الشاشة أو قفل التطبيق ورجع */
    val live by dev.masroofy.app.ApkUpdate.state.collectAsStateWithLifecycle()
    var disk by remember { mutableStateOf(dev.masroofy.app.ApkUpdate.State()) }
    fun check() {
        busy = true
        env.scope.launch {
            Updater.check()
                .onSuccess { info = it; msg = if (it == null) "أنت على آخر نسخة" else ""; if (it != null) disk = dev.masroofy.app.ApkUpdate.snapshot(env.act, it.versionCode) }
                .onFailure { msg = "تعذر الفحص (محتاج نت): " + (it.message ?: "") }
            busy = false
        }
    }
    fun openInstaller(f: java.io.File) {
        val r = runCatching { dev.masroofy.app.ApkUpdate.install(env.act, f) }
        r.onFailure { permErr = "المثبّت مفتحش: " + (it.message ?: "") }
    }
    fun start(u: Updater.Info) {
        permErr = ""
        if (!dev.masroofy.app.ApkUpdate.canInstall(env.act)) {
            dev.masroofy.app.ApkUpdate.openInstallPermission(env.act)
            permErr = "سماح مرة واحدة: فعّل «تثبيت تطبيقات مجهولة» لمصروفي في الشاشة اللي فتحت، وارجع دوس تاني."
            return
        }
        dev.masroofy.app.ApkUpdate.start(env.act, u.apkUrl, u.versionCode)
    }
    LaunchedEffect(Unit) { if (Updater.enabled) check() }
    /* أول ما التنزيل يخلص وإحنا في الشاشة، بنفتح المثبّت على طول */
    LaunchedEffect(live.phase) { if (live.phase == "ready") live.file?.let { openInstaller(it) } }
    Page("تحديث التطبيق", onBack) {
        item { Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Kv("النسخة الحالية", dev.masroofy.app.BuildConfig.VERSION_NAME); Kv("رقم النسخة", dev.masroofy.app.BuildConfig.VERSION_CODE.toString()) } } }
        if (!Updater.enabled) item { Note("فحص التحديث مش متفعّل في البناء ده: اكتب رابط موقعك في version.properties (siteUrl) وابنِ تاني. شوف AUTO-DEPLOY.md.") }
        item { Big("تحقق من وجود تحديث", { check() }, enabled = Updater.enabled && !busy) }
        if (msg.isNotEmpty()) item { Note(msg) }
        info?.let { u ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("في نسخة جديدة: " + u.versionName, style = MaterialTheme.typography.titleMedium)
                        if (u.notes.isNotBlank()) Text(u.notes)
                        val downloading = live.phase == "downloading"
                        val readyFile = if (live.phase == "ready") live.file else disk.file
                        when {
                            downloading -> {
                                LinearProgressIndicator(progress = { live.pct / 100f }, modifier = Modifier.fillMaxWidth())
                                Text("بنزّل التحديث… " + live.pct + "%" + mbLine(live.done, live.total))
                                Text("لو قفلت الشاشة أو التطبيق، التنزيل بيكمّل من مكانه لما ترجع.", style = MaterialTheme.typography.bodySmall)
                            }
                            readyFile != null -> Button(onClick = { openInstaller(readyFile) }, modifier = Modifier.fillMaxWidth()) { Text("تثبيت النسخة الجديدة") }
                            disk.done > 0L -> {
                                LinearProgressIndicator(progress = { disk.pct / 100f }, modifier = Modifier.fillMaxWidth())
                                Text("نزّلت " + disk.pct + "% قبل كده" + mbLine(disk.done, disk.total))
                                Button(onClick = { start(u) }, modifier = Modifier.fillMaxWidth()) { Text("كمّل التنزيل") }
                            }
                            else -> Button(onClick = { start(u) }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("نزّل وثبّت دلوقتي") }
                        }
                        if (live.phase == "error" && live.err.isNotEmpty()) Text(live.err, color = MaterialTheme.colorScheme.error)
                        if (permErr.isNotEmpty()) Text(permErr, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(
                            onClick = { env.act.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u.apkUrl))) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("أو نزّله من المتصفح") }
                        Note("بيتثبّت فوق النسخة الحالية وبياناتك بتفضل زي ما هي (نفس التوقيع).")
                    }
                }
            }
        }
    }
}

/** « · 2 من 3 ميجا» لو الحجم معروف. */
private fun mbLine(done: Long, total: Long): String {
    if (total <= 0L) return ""
    val d = (done / 1048576.0); val t = (total / 1048576.0)
    return " · " + String.format(java.util.Locale.US, "%.1f", d) + " من " + String.format(java.util.Locale.US, "%.1f", t) + " ميجا"
}

// ============================ الراتب والتذكيرات ============================
@Composable fun SalaryScreen(env: Env, onBack: () -> Unit) {
    val st = env.settings; var edit by remember { mutableStateOf(false) }
    val on = st["sal_on"] == "1"; val amt = st["sal_amt"]?.toDoubleOrNull() ?: 0.0; val day = st["sal_day"]?.toIntOrNull() ?: 0; val ym = LocalDate.now().toString().take(7)
    val confirmed = st["sal_last"] == ym; val dueNow = on && day > 0 && LocalDate.now().dayOfMonth >= day && !confirmed
    var perm by remember { mutableStateOf(dev.masroofy.app.notify.Reminders.canNotify(env.act)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perm = it }
    Page("الراتب والتذكيرات", onBack) {
        item { Note("الراتب هنا بيتسجل دخل بس لما تأكد إنك استلمته؛ مفيش دخل بيتسجل لوحده قبل التأكيد. إعدادات الراتب محلية على الجهاز ومش بتتزامن مع الموقع.") }
        item { Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Kv("الراتب", if (on) money(amt) else "مش متفعّل"); if (on) { Kv("يوم الاستلام", "$day"); Kv("حالة الشهر ده", if (confirmed) "اتأكد ✓" else "لسه") } } } }
        if (dueNow) item { Big("أكّد إني استلمت راتب الشهر ده (${fmt(amt)} ج)", { env.run("اتسجل الدخل") {
            val acc = st["sal_acc"] ?: ""; require(env.egpAccs.any { it.id == acc }) { "اختار حساب الراتب من الإعدادات الأول" }
            env.repo.addRawTx(linkedMapOf<String, Any?>("t" to "in", "ts" to tsOf(today()), "acc" to acc, "amt" to amt, "sg" to 1, "egp" to amt, "cat" to (st["sal_cat"] ?: "شغل / مرتب"), "note" to "راتب $ym"))
            env.repo.putSetting("sal_last", ym) } }) }
        item { Big("إعدادات الراتب", { edit = true }, tonal = true) }
        item { Text("إشعارات التذكير", style = MaterialTheme.typography.titleMedium) }
        item { Note("بتجيلك إشعارات الساعة 9 الصبح تقريبًا قبل أقساط الجمعيات والفواتير ومواعيد الديون، وتذكير تأكيد الراتب. الإشعارات محلية ومش محتاجة نت.") }
        item { Big(if (perm) "الإشعارات مفعّلة ✓" else "فعّل الإشعارات", { if (android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }, enabled = !perm) }
    }
    if (edit) FormDialog("إعدادات الراتب", listOf(F("on", "التذكير والتأكيد", "select", listOf("1" to "شغّال", "0" to "مقفول")), F("amt", "قيمة الراتب (جنيه)", "num"), F("day", "يوم الاستلام في الشهر", "num"),
        F("acc", "بيدخل على حساب", "select", env.egpAccs.map { it.id to it.name }), F("cat", "بند الدخل", "select", env.inCats().map { it to it })),
        mapOf("on" to (st["sal_on"] ?: "1"), "amt" to (st["sal_amt"] ?: ""), "day" to (st["sal_day"] ?: ""), "acc" to (st["sal_acc"] ?: env.egpAccs.firstOrNull()?.id ?: ""), "cat" to (st["sal_cat"] ?: "شغل / مرتب")),
        validate = { v -> if (v["on"] == "1" && (numOf(v["amt"] ?: "") <= 0 || numOf(v["day"] ?: "") !in 1.0..31.0)) "اكتب قيمة الراتب ويوم من 1 لـ 31" else if (v["on"] == "1" && (v["acc"] ?: "").isEmpty()) "اختار حساب الراتب" else null }, onDismiss = { edit = false }) { v ->
        env.repo.putSetting("sal_on", v["on"] ?: "0"); env.repo.putSetting("sal_amt", numOf(v["amt"] ?: "").toString().removeSuffix(".0")); env.repo.putSetting("sal_day", numOf(v["day"] ?: "").toInt().toString())
        env.repo.putSetting("sal_acc", v["acc"] ?: ""); env.repo.putSetting("sal_cat", v["cat"] ?: "شغل / مرتب") }
}

// ============================ تفاصيل حساب وكشف حركة ============================
@Composable fun AccountDetailScreen(env: Env, accId: String, onBack: () -> Unit) {
    val a = env.ledger.accounts.firstOrNull { it.id == accId }
    var edit by remember { mutableStateOf(false) }
    if (a == null) { Page("الحساب", onBack) { item { Note("الحساب مش موجود.") } }; return }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) env.run("اتصدّر الكشف") { withContext(Dispatchers.IO) { env.act.contentResolver.openOutputStream(uri)!!.use { it.write(env.ledger.statementCsv(a).toByteArray(Charsets.UTF_8)) } } } }
    val u = if (a.unit == "EGP") "ج" else a.unit; val rows = env.ledger.statement(a).reversed()
    Page(a.name, onBack) {
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${fmt(env.ledger.balance(a))} $u", style = MaterialTheme.typography.headlineMedium)
            if (a.unit != "EGP") Kv("القيمة بالجنيه", money(env.ledger.valueEgp(a)))
            Kv("إجمالي الداخل", fmt(env.ledger.totalIn(a))); Kv("إجمالي الخارج", fmt(env.ledger.totalOut(a))); Kv("رصيد افتتاحي", fmt(a.open)) } } }
        item { Big("تعديل الاسم / أرشفة", { edit = true }, tonal = true) }
        item { Big("تصدير كشف الحساب (CSV)", { csv.launch(a.name + ".csv") }, tonal = true) }
        item { Text("كشف الحساب", style = MaterialTheme.typography.titleMedium) }
        if (rows.isEmpty()) item { Note("مفيش حركات على الحساب ده.") }
        items(rows, key = { it.tx.id }) { r -> Tile(txTitle(env.ledger, r.tx), r.tx.ts.replace('T', ' '), (if (r.delta >= 0) "+" else "−") + fmt(kotlin.math.abs(r.delta)) + "\nالرصيد ${fmt(r.balanceAfter)}") }
    }
    if (edit) FormDialog("تعديل الحساب", listOf(F("name", "الاسم"), F("arch", "الحالة", "select", listOf("0" to "ظاهر", "1" to "مؤرشف")), F("pin", "تثبيت في الأول", "select", listOf("0" to "لا", "1" to "أيوه"))),
        mapOf("name" to a.name, "arch" to (if (a.archived) "1" else "0"), "pin" to (if (a.pinned) "1" else "0")), validate = { if ((it["name"] ?: "").isBlank()) "اكتب الاسم" else null }, onDismiss = { edit = false }) { v ->
        env.repo.updateAccount(a.id, v["name"]!!, v["arch"] == "1", v["pin"] == "1") }
}

// ============================ تفاصيل/تعديل حركة ============================
@Composable fun TxEditDialog(env: Env, t: Tx, onDismiss: () -> Unit) {
    val editable = t.type == TxType.IN || t.type == TxType.OUT
    val cats = if (t.type == TxType.IN) env.inCats() else env.outCats()
    val head = "${env.accName(t.acc)} · ${t.ts.replace('T', ' ')}"
    var confirmDel by remember { mutableStateOf(false) }
    if (!editable) { AlertDialog(onDismissRequest = onDismiss, title = { Text("تفاصيل الحركة") }, text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(head); Text("المبلغ: ${fmt(t.amt)}"); if (t.note.isNotBlank()) Text(t.note)
        Note("الحركة دي مرتبطة بدين/أمانة/جمعية/تحويل. عدّلها من شاشتها الأصلية، أو احذفها وسجّلها صح.") } },
        confirmButton = { TextButton(onDismiss) { Text("تمام") } },
        dismissButton = { TextButton({ confirmDel = true }) { Text("حذف الحركة", color = MaterialTheme.colorScheme.error) } })
        if (confirmDel) AlertDialog(onDismissRequest = { confirmDel = false }, title = { Text("تحذف الحركة؟") },
            text = { Text("هتتشال من القوائم ومن الحساب. تقدر ترجّعها من «سجل العمليات والمحذوفات».") },
            confirmButton = { TextButton({ confirmDel = false; env.run("اتحذفت") { env.repo.deleteTx(t.id) }; onDismiss() }) { Text("حذف", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmDel = false }) { Text("إلغاء") } })
        return }
    FormDialog("تعديل الحركة", listOf(F("h", "", "hint", text = { head }), F("amt", "المبلغ", "num"), F("cat", "البند", "select", (cats + t.cat).distinct().map { it to it }), F("note", "ملاحظة")),
        mapOf("amt" to t.amt.toString().removeSuffix(".0"), "cat" to t.cat, "note" to t.note), validate = { if (numOf(it["amt"] ?: "") <= 0) "اكتب مبلغ أكبر من صفر" else null },
        onDelete = { env.repo.deleteTx(t.id) }, deleteLabel = "حذف الحركة", onDismiss = onDismiss) { v -> env.repo.editTx(t.id, numOf(v["amt"]!!), v["cat"] ?: t.cat, v["note"] ?: "") }
}

// ============================ الأمان: تغيير الرقم السري ============================
@Composable fun SecurityScreen(env: Env, onBack: () -> Unit) {
    var old by remember { mutableStateOf("") }; var n1 by remember { mutableStateOf("") }; var n2 by remember { mutableStateOf("") }; var msg by remember { mutableStateOf("") }
    val pt = androidx.compose.ui.text.input.PasswordVisualTransformation()
    Page("الأمان", onBack) {
        item { Note("الرقم السري بيحمي فتح التطبيق على الجهاز ده. مش بيتبعت لأي مكان.") }
        item { OutlinedTextField(old, { old = it.filter(Char::isDigit).take(8) }, label = { Text("الرقم الحالي") }, singleLine = true, visualTransformation = pt, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(n1, { n1 = it.filter(Char::isDigit).take(8) }, label = { Text("الرقم الجديد (4 إلى 8)") }, singleLine = true, visualTransformation = pt, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(n2, { n2 = it.filter(Char::isDigit).take(8) }, label = { Text("تأكيد الجديد") }, singleLine = true, visualTransformation = pt, modifier = Modifier.fillMaxWidth()) }
        item { Big("تغيير الرقم السري", {
            if (n1.length !in 4..8) msg = "الرقم الجديد من 4 لـ 8 أرقام." else if (n1 != n2) msg = "التأكيد مش مطابق."
            else when (val r = env.app.pins.verify(old)) {
                dev.masroofy.app.security.PinStore.Result.Ok -> { env.app.pins.setPin(n1); msg = "اتغيّر الرقم السري."; old = ""; n1 = ""; n2 = "" }
                is dev.masroofy.app.security.PinStore.Result.Wrong -> msg = "الرقم الحالي غلط (باقي ${r.left} محاولات)."
                is dev.masroofy.app.security.PinStore.Result.Locked -> msg = "محاولات كتير. استنى ${r.ms / 1000} ثانية." } }, enabled = old.length >= 4) }
        if (msg.isNotEmpty()) item { Text(msg) }
    }
}

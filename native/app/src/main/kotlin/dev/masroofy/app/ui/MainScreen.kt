package dev.masroofy.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.masroofy.app.MasroofyApp
import dev.masroofy.core.*
import kotlinx.coroutines.launch

private enum class Tab(val label: String) { HOME("الرئيسية"), ACCOUNTS("الحسابات"), OPS("العمليات"), REPORTS("التقارير"), MORE("المزيد") }

data class SheetRequest(val kind: TxKind, val accId: String = "")
enum class TxKind(val label: String) { INCOME("دخل"), EXPENSE("مصروف"), TRANSFER("تحويل") }

@Composable fun MainScreen(act: androidx.fragment.app.FragmentActivity, app: MasroofyApp) {
    var ownerKey by remember { mutableStateOf(app.owner + "/" + app.reg.activePid) }
    val repo = remember(ownerKey) { app.openRepo() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(ownerKey) { repo.seedIfEmpty() }
    val ledger by repo.ledger.collectAsStateWithLifecycle(initialValue = Ledger(emptyList(), emptyList()))
    val pending by repo.pendingSync.collectAsStateWithLifecycle(initialValue = 0)
    val txJs by repo.txJs.collectAsStateWithLifecycle(initialValue = emptyList())
    val cats by repo.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val budgets by repo.budgets.collectAsStateWithLifecycle(initialValue = emptyMap())
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = emptyMap())
    var tab by remember { mutableStateOf(Tab.HOME) }
    var sheet by remember { mutableStateOf<SheetRequest?>(null) }
    var addAcc by remember { mutableStateOf(false) }
    var showCloud by remember { mutableStateOf(false) }
    var restoreJson by remember { mutableStateOf<String?>(null) }
    var screen by remember { mutableStateOf<String?>(null) }
    var editTx by remember { mutableStateOf<Tx?>(null) }
    val snack = remember { SnackbarHostState() }
    val env = Env(act, app, repo, ledger, txJs, snack, scope, cats, budgets, settings, pending)
    androidx.activity.compose.BackHandler(enabled = screen != null) { screen = null }
    val back = { screen = null }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (screen == null) NavigationBar {
            Tab.values().forEach { t ->
                NavigationBarItem(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) }, icon = {
                    Icon(when (t) { Tab.HOME -> Icons.Filled.Home; Tab.ACCOUNTS -> Icons.Filled.AccountBalanceWallet; Tab.OPS -> Icons.Filled.SwapVert; Tab.REPORTS -> Icons.Filled.BarChart; Tab.MORE -> Icons.Filled.Menu }, null)
                })
            } } },
        floatingActionButton = { if (screen == null) FloatingActionButton(onClick = { if (ledger.accounts.none { !it.archived }) { addAcc = true; tab = Tab.ACCOUNTS } else sheet = SheetRequest(TxKind.EXPENSE) }) { Icon(Icons.Filled.Add, "إضافة") } }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val sc = screen
            if (sc != null) when {
                sc == "debts" -> DebtsScreen(env, back); sc == "trusts" -> TrustsScreen(env, back); sc == "jams" -> JamsScreen(env, back)
                sc == "bills" -> BillsScreen(env, back); sc == "goals" -> GoalsScreen(env, back)
                sc == "invs" -> InvestScreen(env, back) { screen = "prices" }; sc == "prices" -> PricesScreen(env, back)
                sc == "budgets" -> BudgetsScreen(env, back); sc == "cats" -> CategoriesScreen(env, back)
                sc == "alerts" -> AlertsScreen(env, back); sc == "calendar" -> CalendarScreen(env, back)
                sc == "zakat" -> ZakatScreen(env, back); sc == "assistant" -> AssistantScreen(env, back)
                sc == "recon" -> ReconScreen(env, back); sc == "audit" -> AuditScreen(env, back)
                sc == "profiles" -> ProfilesScreen(env, back) { ownerKey = app.owner + "/" + app.reg.activePid; screen = null; tab = Tab.HOME }
                sc == "backup" -> BackupScreen(env, back, onRestoreFile = { restoreJson = it; showCloud = true }, onCloud = { showCloud = true })
                sc == "update" -> UpdateScreen(env, back); sc == "security" -> SecurityScreen(env, back); sc == "salary" -> SalaryScreen(env, back)
                sc.startsWith("acc:") -> AccountDetailScreen(env, sc.removePrefix("acc:")) { screen = null }
                else -> screen = null
            } else when (tab) {
                Tab.HOME -> HomeTab(ledger, pending, app, onAll = { tab = Tab.OPS }, onCloud = { showCloud = true }, onAddAcc = { addAcc = true },
                    onSync = { if (app.isLinked && app.reg.syncEnabled) { dev.masroofy.app.sync.SyncScheduler.kick(act, 0); env.toast("بدأت المزامنة...") } else showCloud = true },
                    onBackup = { screen = "backup" }, onUpdate = { screen = "update" }, onOpen = { screen = it })
                Tab.ACCOUNTS -> AccountsTab(ledger, onQuick = { k, id -> sheet = SheetRequest(k, id) }, onAdd = { addAcc = true }, onDetail = { screen = "acc:$it" })
                Tab.OPS -> OpsTab(ledger, onOpen = { editTx = it }, onDelete = { id -> scope.launch { repo.deleteTx(id); snack.showSnackbar("اتحذفت. تقدر تسترجعها من سجل العمليات والمحذوفات.") } })
                Tab.REPORTS -> ReportsTab(ledger)
                Tab.MORE -> MoreTab(act, app, onCloud = { showCloud = true }, onOpen = { screen = it })
            }
        }
    }
    editTx?.let { t -> TxEditDialog(env, t) { editTx = null } }
    sheet?.let { req ->
        TxSheet(ledger, req, onDismiss = { sheet = null }, onSave = { txs ->
            scope.launch {
                runCatching { repo.addTxs(txs) }.onSuccess { sheet = null; snack.showSnackbar("اتحفظت على جهازك") }.onFailure { snack.showSnackbar(it.message ?: "تعذر الحفظ") }
            }
        })
    }
    if (showCloud) AccountScreen(act, app, initialJson = restoreJson, onLinked = { ownerKey = app.owner + "/" + app.reg.activePid; (act as? dev.masroofy.app.MainActivity)?.restartListen() }) { showCloud = false; restoreJson = null }
    if (addAcc) AddAccountDialog(onDismiss = { addAcc = false }) { n, t, o, u, k -> scope.launch { runCatching { repo.addAccount(n, t, o, u, k) }.onSuccess { addAcc = false }.onFailure { snack.showSnackbar(it.message ?: "تعذر الحفظ") } } }
}

@Composable private fun HomeTab(l: Ledger, pending: Int, app: MasroofyApp, onAll: () -> Unit, onCloud: () -> Unit, onAddAcc: () -> Unit, onSync: () -> Unit, onBackup: () -> Unit, onUpdate: () -> Unit, onOpen: (String) -> Unit) {
    val f = l.flow(); val linked = app.isLinked && app.reg.syncEnabled
    val ago = app.reg.lastOk.let { if (it <= 0) "لسه ما اتزامنش" else java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(it)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(20.dp)) {
                    Text("إجمالي الأموال", style = MaterialTheme.typography.labelLarge)
                    Text("${fmt(l.holdTotal())} ج.م", style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("السيولة المتاحة: ${fmt(l.liquidMine())}   •   لدى الغير: ${fmt(l.heldWithOthers())}", style = MaterialTheme.typography.bodyMedium)
                    Text("صافي الثروة: ${fmt(l.netWorth())} ج.م", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("الدخل", fmt(f.income), Modifier.weight(1f)); StatCard("المصروف", fmt(f.expense), Modifier.weight(1f)); StatCard("الادخار", "${f.savingPct}%", Modifier.weight(1f))
        } }
        if (l.accounts.isEmpty()) item {
            Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("مفيش حسابات لسه", style = MaterialTheme.typography.titleMedium)
                Text("هات بياناتك القديمة من السحابة، أو ابدأ بحساب جديد.", style = MaterialTheme.typography.bodyMedium)
                Button(onCloud, Modifier.fillMaxWidth()) { Text("الدخول وجلب بياناتي من السحابة") }
                OutlinedButton(onAddAcc, Modifier.fillMaxWidth()) { Text("إضافة حساب جديد") }
            } }
        }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (linked) (if (pending == 0) "✓ متزامن مع الموقع" else "⟳ $pending تعديل مستني المزامنة") else "محفوظ على جهازك بس. سجّل دخول علشان الموقع والتطبيق يتزامنوا وتتحفظ بياناتك.", style = MaterialTheme.typography.titleMedium)
            if (linked) Text("آخر مزامنة ناجحة: $ago", style = MaterialTheme.typography.bodyMedium)
            if (linked && app.reg.lastError.isNotEmpty()) Text("آخر مشكلة: " + app.reg.lastError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onSync, Modifier.weight(1f).heightIn(min = 56.dp)) { Icon(Icons.Filled.Sync, null); Spacer(Modifier.width(6.dp)); Text(if (linked) "مزامنة" else "دخول") }
                FilledTonalButton(onBackup, Modifier.weight(1f).heightIn(min = 56.dp)) { Icon(Icons.Filled.Backup, null); Spacer(Modifier.width(6.dp)); Text("نسخ احتياطي") }
                FilledTonalButton(onUpdate, Modifier.weight(1f).heightIn(min = 56.dp)) { Icon(Icons.Filled.SystemUpdate, null); Spacer(Modifier.width(6.dp)); Text("تحديث") } } } } }
        item { Text("اختصارات", style = MaterialTheme.typography.titleMedium) }
        item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(listOf("debts" to "الديون", "trusts" to "الأمانات", "jams" to "الجمعيات"), listOf("bills" to "الفواتير", "goals" to "الأهداف", "calendar" to "التقويم"), listOf("alerts" to "التنبيهات", "budgets" to "الميزانيات", "assistant" to "المساعد")).forEach { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { r.forEach { (k, n) -> OutlinedButton({ onOpen(k) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(n) } } } } } }
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("آخر العمليات", style = MaterialTheme.typography.titleMedium); TextButton(onAll) { Text("الكل") } } }
        items(l.txs.sortedByDescending { it.ts }.take(5)) { TxRow(l, it, null) }
    }
}

@Composable private fun StatCard(t: String, v: String, m: Modifier) = Card(m) { Column(Modifier.padding(12.dp)) { Text(t, style = MaterialTheme.typography.labelMedium); Text(v, style = MaterialTheme.typography.titleMedium) } }

@Composable private fun AccountsTab(l: Ledger, onQuick: (TxKind, String) -> Unit, onAdd: () -> Unit, onDetail: (String) -> Unit) {
    var q by remember { mutableStateOf("") }; var open by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, label = { Text("بحث في الحسابات") }, singleLine = true, modifier = Modifier.weight(1f))
            IconButton(onAdd) { Icon(Icons.Filled.Add, "حساب جديد") }
        } }
        if (l.accounts.isEmpty()) item { Text("مفيش حسابات. دوس + فوق لإضافة حساب، أو هات بياناتك من المزيد ← الحساب والمزامنة.") }
        items(l.accounts.filter { !it.archived && it.name.contains(q, true) }, key = { it.id }) { a ->
            Card(Modifier.fillMaxWidth().clickable { open = if (open == a.id) null else a.id }) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column { Text(a.name, style = MaterialTheme.typography.titleMedium); Text(a.type.key, style = MaterialTheme.typography.labelSmall) }
                        Text("${fmt(l.balance(a))} ${if (a.unit == "EGP") "ج.م" else a.unit}", style = MaterialTheme.typography.titleMedium)
                    }
                    if (open == a.id) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ onQuick(TxKind.INCOME, a.id) }, Modifier.heightIn(min = 48.dp)) { Text("+") }
                        FilledTonalButton({ onQuick(TxKind.EXPENSE, a.id) }) { Text("−") }
                        FilledTonalButton({ onQuick(TxKind.TRANSFER, a.id) }) { Text("⇄") }
                        OutlinedButton({ onDetail(a.id) }) { Text("كشف / تعديل") }
                    }
                }
            }
        }
    }
}

@Composable private fun OpsTab(l: Ledger, onOpen: (Tx) -> Unit, onDelete: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { OutlinedTextField(q, { q = it }, label = { Text("بحث في العمليات") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        items(l.txs.sortedByDescending { it.ts }.filter { q.isBlank() || (it.note + it.cat).contains(q, true) }, key = { it.id }) { TxRow(l, it, onDelete, onOpen) }
    }
}

@Composable private fun TxRow(l: Ledger, t: Tx, onDelete: ((String) -> Unit)?, onOpen: ((Tx) -> Unit)? = null) {
    val a = l.accounts.firstOrNull { it.id == t.acc }; val b = l.accounts.firstOrNull { it.id == t.to }
    val title = when (t.type) { TxType.MOVE -> "تحويل ${a?.name ?: "—"} ← ${b?.name ?: "—"}"; TxType.ADJ -> "تسوية رصيد"; else -> t.cat.ifBlank { t.type.key } }
    ListItem(
        modifier = if (onOpen != null) Modifier.clickable { onOpen(t) } else Modifier,
        headlineContent = { Text(title) },
        supportingContent = { Text(t.ts.replace('T', ' ') + (a?.let { " • " + it.name } ?: "")) },
        trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (t.type == TxType.MOVE) "" else if (t.sign > 0) "+" else "−") + fmt(t.amt))
            if (onDelete != null) IconButton({ onDelete(t.id) }) { Icon(Icons.Filled.Delete, "حذف") }
        } }
    )
}


@Composable private fun AddAccountDialog(onDismiss: () -> Unit, onSave: (String, AccountType, Double, String, Int) -> Unit) {
    var n by remember { mutableStateOf("") }; var t by remember { mutableStateOf(AccountType.CASH) }; var o by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("USD") }; var karat by remember { mutableIntStateOf(21) }
    val names = mapOf(AccountType.CASH to "كاش", AccountType.BANK to "بنك", AccountType.WALLET to "محفظة", AccountType.GOLD to "ذهب", AccountType.FX to "عملة أجنبية", AccountType.WITHP to "لدى الغير", AccountType.OTHER to "أخرى")
    AlertDialog(onDismissRequest = onDismiss, title = { Text("حساب جديد") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(n, { n = it }, label = { Text("الاسم") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { AccountType.values().forEach { x -> FilterChip(t == x, { t = x }, label = { Text(names[x] ?: x.key) }) } }
            if (t == AccountType.GOLD) { Text("العيار"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(24, 21, 18).forEach { k -> FilterChip(karat == k, { karat = k }, label = { Text("$k") }) } }; Text("الرصيد بالجرام", style = MaterialTheme.typography.bodySmall) }
            if (t == AccountType.FX) { Text("العملة"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("USD", "EUR", "SAR", "AED", "GBP").forEach { c -> FilterChip(unit == c, { unit = c }, label = { Text(c) }) } } }
            OutlinedTextField(o, { o = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("الرصيد الافتتاحي (مرة واحدة فقط)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }, confirmButton = { TextButton({ onSave(n, t, o.toDoubleOrNull() ?: 0.0, if (t == AccountType.FX) unit else t.unit, karat) }, enabled = n.isNotBlank()) { Text("حفظ") } }, dismissButton = { TextButton(onDismiss) { Text("إلغاء") } })
}

@Composable private fun MoreTab(act: androidx.fragment.app.FragmentActivity, app: MasroofyApp, onCloud: () -> Unit, onOpen: (String) -> Unit) {
    var bio by remember { mutableStateOf(app.pins.biometricEnabled) }
    var q by remember { mutableStateOf("") }
    val groups = listOf(
        "أموالي" to listOf("debts" to "الديون", "trusts" to "الأمانات", "jams" to "الجمعيات", "bills" to "الفواتير والأقساط", "goals" to "الأهداف", "invs" to "الاستثمارات", "prices" to "أسعار الذهب والعملات", "salary" to "الراتب والتذكيرات"),
        "تخطيط وتحليل" to listOf("budgets" to "الميزانيات", "calendar" to "التقويم", "alerts" to "التنبيهات", "zakat" to "حاسبة الزكاة", "assistant" to "المساعد المالي"),
        "ضبط البيانات" to listOf("recon" to "جرد الحسابات", "cats" to "بنود الدخل والمصروف", "audit" to "سجل العمليات والمحذوفات", "profiles" to "الملفات الشخصية"),
        "النظام" to listOf("backup" to "النسخ الاحتياطي", "security" to "الأمان والرقم السري", "update" to "تحديث التطبيق"))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OutlinedTextField(q, { q = it }, label = { Text("ابحث في المزيد") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        if (q.isBlank() || "الحساب والمزامنة جوجل سحابة تسجيل دخول استيراد".contains(q)) item { Card(Modifier.fillMaxWidth().clickable { onCloud() }) { Text("الحساب والمزامنة والاستيراد", Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium) } }
        groups.forEach { (g, items) -> val f = items.filter { q.isBlank() || it.second.contains(q) }
            if (f.isNotEmpty()) { item(key = "g$g") { Text(g, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp)) }
                f.forEach { (k, n) -> item(key = k) { Card(Modifier.fillMaxWidth().clickable { onOpen(k) }) { Text(n, Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium) } } } } }
        if (q.isBlank() || "البصمة الأمان".contains(q)) item { Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) { Text("الفتح بالبصمة / الوجه", style = MaterialTheme.typography.titleMedium)
                    if (!dev.masroofy.app.security.Biometric.available(act)) Text("غير متاحة: سجّل بصمة في إعدادات الهاتف", style = MaterialTheme.typography.bodySmall) }
                Switch(bio, { v ->
                    if (!v) { app.pins.biometricEnabled = false; bio = false }
                    else dev.masroofy.app.security.Biometric.prompt(act, "تأكيد تفعيل البصمة", { app.pins.biometricEnabled = true; bio = true })
                }, enabled = dev.masroofy.app.security.Biometric.available(act))
            } } }
    }
}

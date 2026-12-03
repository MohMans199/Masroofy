package dev.masroofy.app.ui

import androidx.compose.foundation.clickable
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun MainScreen(act: androidx.fragment.app.FragmentActivity, app: MasroofyApp) {
    var ownerKey by remember { mutableStateOf(app.owner) }
    val repo = remember(ownerKey) { app.openRepo() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { repo.seedIfEmpty() }
    val ledger by repo.ledger.collectAsStateWithLifecycle(initialValue = Ledger(emptyList(), emptyList()))
    val pending by repo.pendingSync.collectAsStateWithLifecycle(initialValue = 0)
    var tab by remember { mutableStateOf(Tab.HOME) }
    var sheet by remember { mutableStateOf<SheetRequest?>(null) }
    var addAcc by remember { mutableStateOf(false) }
    var showCloud by remember { mutableStateOf(false) }
    var showList by remember { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                Tab.values().forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) }, icon = {
                        Icon(when (t) { Tab.HOME -> Icons.Filled.Home; Tab.ACCOUNTS -> Icons.Filled.AccountBalanceWallet; Tab.OPS -> Icons.Filled.SwapVert; Tab.REPORTS -> Icons.Filled.BarChart; Tab.MORE -> Icons.Filled.Menu }, null)
                    })
                }
            }
        },
        floatingActionButton = { FloatingActionButton(onClick = { if (ledger.accounts.none { !it.archived }) { addAcc = true; tab = Tab.ACCOUNTS } else sheet = SheetRequest(TxKind.EXPENSE) }) { Icon(Icons.Filled.Add, "إضافة") } }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeTab(ledger, pending, app.isLinked, onAll = { tab = Tab.OPS }, onCloud = { showCloud = true }, onAddAcc = { addAcc = true })
                Tab.ACCOUNTS -> AccountsTab(ledger, onQuick = { k, id -> sheet = SheetRequest(k, id) }, onAdd = { addAcc = true })
                Tab.OPS -> OpsTab(ledger, onDelete = { id -> scope.launch { repo.deleteTx(id); snack.showSnackbar("اتحذفت. الحذف متسجّل في السجل.") } })
                Tab.REPORTS -> ReportsTab(ledger)
                Tab.MORE -> MoreTab(act, app, onCloud = { showCloud = true }, onList = { showList = it })
            }
        }
    }
    sheet?.let { req ->
        TxSheet(ledger, req, onDismiss = { sheet = null }, onSave = { txs ->
            scope.launch {
                runCatching { repo.addTxs(txs) }.onSuccess { sheet = null; snack.showSnackbar("اتحفظت على جهازك") }.onFailure { snack.showSnackbar(it.message ?: "تعذر الحفظ") }
            }
        })
    }
    if (showCloud) AccountScreen(act, app, onLinked = { ownerKey = app.owner; (act as? dev.masroofy.app.MainActivity)?.restartListen() }) { showCloud = false }
    showList?.let { k -> ListsSheet(k, repo, ledger) { showList = null } }
    if (addAcc) AddAccountDialog(onDismiss = { addAcc = false }) { n, t, o -> scope.launch { repo.addAccount(n, t, o); addAcc = false } }
}

@Composable private fun HomeTab(l: Ledger, pending: Int, linked: Boolean, onAll: () -> Unit, onCloud: () -> Unit, onAddAcc: () -> Unit) {
    val f = l.flow()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(20.dp)) {
                    Text("إجمالي الأموال", style = MaterialTheme.typography.labelLarge)
                    Text("${fmt(l.holdTotal())} ج.م", style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("السيولة المتاحة: ${fmt(l.liquidMine())}   •   لدى الغير: ${fmt(l.heldWithOthers())}", style = MaterialTheme.typography.bodyMedium)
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
        item { Text(if (linked) (if (pending == 0) "✓ متزامن مع الموقع" else "⟳ $pending تعديل مستني المزامنة") else "محفوظ على جهازك. اربط حسابك من المزيد ← الحساب والمزامنة عشان الموقع والتطبيق يتزامنوا.", style = MaterialTheme.typography.bodySmall) }
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("آخر العمليات", style = MaterialTheme.typography.titleMedium); TextButton(onAll) { Text("الكل") } } }
        items(l.txs.sortedByDescending { it.ts }.take(5)) { TxRow(l, it, null) }
    }
}

@Composable private fun StatCard(t: String, v: String, m: Modifier) = Card(m) { Column(Modifier.padding(12.dp)) { Text(t, style = MaterialTheme.typography.labelMedium); Text(v, style = MaterialTheme.typography.titleMedium) } }

@Composable private fun AccountsTab(l: Ledger, onQuick: (TxKind, String) -> Unit, onAdd: () -> Unit) {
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
                        FilledTonalButton({ onQuick(TxKind.INCOME, a.id) }) { Text("+") }
                        FilledTonalButton({ onQuick(TxKind.EXPENSE, a.id) }) { Text("−") }
                        FilledTonalButton({ onQuick(TxKind.TRANSFER, a.id) }) { Text("⇄") }
                    }
                }
            }
        }
    }
}

@Composable private fun OpsTab(l: Ledger, onDelete: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { OutlinedTextField(q, { q = it }, label = { Text("بحث في العمليات") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        items(l.txs.sortedByDescending { it.ts }.filter { q.isBlank() || (it.note + it.cat).contains(q, true) }, key = { it.id }) { TxRow(l, it, onDelete) }
    }
}

@Composable private fun TxRow(l: Ledger, t: Tx, onDelete: ((String) -> Unit)?) {
    val a = l.accounts.firstOrNull { it.id == t.acc }; val b = l.accounts.firstOrNull { it.id == t.to }
    val title = when (t.type) { TxType.MOVE -> "تحويل ${a?.name ?: "—"} ← ${b?.name ?: "—"}"; TxType.ADJ -> "تسوية رصيد"; else -> t.cat.ifBlank { t.type.key } }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(t.ts.replace('T', ' ') + (a?.let { " • " + it.name } ?: "")) },
        trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (t.type == TxType.MOVE) "" else if (t.sign > 0) "+" else "−") + fmt(t.amt))
            if (onDelete != null) IconButton({ onDelete(t.id) }) { Icon(Icons.Filled.Delete, "حذف") }
        } }
    )
}


@Composable private fun AddAccountDialog(onDismiss: () -> Unit, onSave: (String, AccountType, Double) -> Unit) {
    var n by remember { mutableStateOf("") }; var t by remember { mutableStateOf(AccountType.CASH) }; var o by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("حساب جديد") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(n, { n = it }, label = { Text("الاسم") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(AccountType.CASH, AccountType.BANK, AccountType.WALLET, AccountType.WITHP).forEach { x ->
                FilterChip(t == x, { t = x }, label = { Text(when (x) { AccountType.CASH -> "كاش"; AccountType.BANK -> "بنك"; AccountType.WALLET -> "محفظة"; else -> "لدى الغير" }) }) } }
            OutlinedTextField(o, { o = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("الرصيد الافتتاحي (مرة واحدة فقط)") }, singleLine = true)
        }
    }, confirmButton = { TextButton({ onSave(n, t, o.toDoubleOrNull() ?: 0.0) }, enabled = n.isNotBlank()) { Text("حفظ") } }, dismissButton = { TextButton(onDismiss) { Text("إلغاء") } })
}

@Composable private fun MoreTab(act: androidx.fragment.app.FragmentActivity, app: MasroofyApp, onCloud: () -> Unit, onList: (String) -> Unit) {
    var bio by remember { mutableStateOf(app.pins.biometricEnabled) }
    var q by remember { mutableStateOf("") }; var openG by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { OutlinedTextField(q, { q = it }, label = { Text("ابحث في المزيد") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        if (q.isBlank() || "الحساب والمزامنة جوجل سحابة".contains(q)) item { Card(Modifier.fillMaxWidth().clickable { onCloud() }) { Text("الحساب والمزامنة (جوجل / السحابة)", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) } }
        if (q.isBlank() || "البصمة الأمان".contains(q)) item { Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) { Text("الفتح بالبصمة / الوجه", style = MaterialTheme.typography.titleMedium)
                    if (!dev.masroofy.app.security.Biometric.available(act)) Text("غير متاحة: سجّل بصمة في إعدادات الهاتف", style = MaterialTheme.typography.bodySmall) }
                Switch(bio, { v ->
                    if (!v) { app.pins.biometricEnabled = false; bio = false }
                    else dev.masroofy.app.security.Biometric.prompt(act, "تأكيد تفعيل البصمة", { app.pins.biometricEnabled = true; bio = true })
                }, enabled = dev.masroofy.app.security.Biometric.available(act))
            } } }
        item { Text("بياناتك (الإضافة والتعديل من الموقع بيظهروا هنا تلقائيًا بعد الربط)", style = MaterialTheme.typography.labelLarge) }
        listOf("debts" to "الديون", "trusts" to "الأمانات", "jams" to "الجمعيات", "goals" to "الأهداف", "bills" to "الفواتير والأقساط", "invs" to "الاستثمارات")
            .filter { q.isBlank() || it.second.contains(q) }.forEach { (k, n) -> item(key = k) { Card(Modifier.fillMaxWidth().clickable { onList(k) }) { Text(n, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) } } }
        if (q.isBlank() || "نسخة احتياطية".contains(q)) item { var info by remember { mutableStateOf("") }
            Card(Modifier.fillMaxWidth().clickable { info = runCatching { "اتحفظت: " + dev.masroofy.app.data.LocalBackup.write(app, "manual").name }.getOrElse { "تعذر الحفظ: ${it.message}" } }) { Column(Modifier.padding(16.dp)) {
                Text("نسخة احتياطية محلية (JSON بصيغة الموقع)", style = MaterialTheme.typography.titleMedium); if (info.isNotEmpty()) Text(info, style = MaterialTheme.typography.bodySmall) } } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ListsSheet(kind: String, repo: dev.masroofy.app.data.Repository, l: Ledger, onClose: () -> Unit) {
    val flow = when (kind) { "debts" -> repo.debtItems; "trusts" -> repo.trustItems; "jams" -> repo.jamItems; "goals" -> repo.goalItems; "bills" -> repo.billItems; else -> repo.invItems }
    val items by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    ModalBottomSheet(onDismissRequest = onClose) { Box(Modifier.heightIn(min = 300.dp, max = 640.dp)) {
        ItemList(items, "مفيش عناصر هنا لسه.") { j -> when (kind) {
            "debts" -> l.debts.firstOrNull { it.id == j["id"] }?.let { d -> l.debtStats(d).let { "المدفوع ${fmt(it.paid)} • المتبقي ${fmt(it.left)}" } }
            "trusts" -> l.trusts.firstOrNull { it.id == j["id"] }?.let { t -> l.trustStats(t).let { "مستلم ${fmt(it.rec)} • صُرف ${fmt(it.spent)} • مردود ${fmt(it.ret)} • المتبقي ${fmt(it.left)}" } }
            else -> null } } } }
}

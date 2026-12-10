package dev.masroofy.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
    // مزامنة تلقائية: أول ما يفتح التطبيق، وكل مرة يرجع النت، وكل مرة يسحب لتحت في الرئيسية — من غير ما يفتح أي شاشة.
    val appCtx = act.applicationContext
    LaunchedEffect(app.isLinked) { if (app.isLinked && app.reg.syncEnabled) dev.masroofy.app.sync.SyncScheduler.kick(appCtx, 0) }
    DisposableEffect(app.isLinked) {
        if (!app.isLinked || !app.reg.syncEnabled) return@DisposableEffect onDispose { }
        val cm = appCtx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { dev.masroofy.app.sync.SyncScheduler.kick(appCtx, 0) }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm.unregisterNetworkCallback(cb) } }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (screen == null) NavigationBar {
            Tab.values().forEach { t ->
                NavigationBarItem(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) }, icon = {
                    Icon(when (t) { Tab.HOME -> Icons.Filled.Home; Tab.ACCOUNTS -> Icons.Filled.AccountBalanceWallet; Tab.OPS -> Icons.Filled.SwapVert; Tab.REPORTS -> Icons.Filled.BarChart; Tab.MORE -> Icons.Filled.Menu }, null)
                })
            } } },
        floatingActionButton = { if (screen == null) FloatingActionButton(onClick = { if (ledger.accounts.none { !it.archived }) { addAcc = true; tab = Tab.ACCOUNTS } else sheet = SheetRequest(TxKind.EXPENSE) },
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Filled.Add, "إضافة") } }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val sc = screen
            if (sc != null) when {
                sc == "debts" -> DebtsScreen(env, back); sc == "trusts" -> TrustsScreen(env, back); sc == "jams" -> JamsScreen(env, back)
                sc == "bills" -> BillsScreen(env, back); sc == "goals" -> GoalsScreen(env, back)
                sc == "invs" -> InvestScreen(env, back) { screen = "prices" }; sc == "prices" -> PricesScreen(env, back)
                sc == "budgets" -> BudgetsScreen(env, back); sc == "cats" -> CategoriesScreen(env, back)
                sc == "alerts" -> AlertsScreen(env, back); sc == "calendar" -> CalendarScreen(env, back)
                sc == "insights" -> InsightsScreen(env, back)
                sc == "profile" -> ProfileScreen(env, back, onOpen = { screen = it }, onCloud = { showCloud = true },
                    onSignedOut = { ownerKey = app.owner + "/" + app.reg.activePid; screen = null; tab = Tab.HOME })
                sc == "held" -> HeldScreen(env, back)
                sc == "zakat" -> ZakatScreen(env, back); sc == "assistant" -> AssistantScreen(env, back)
                sc == "recon" -> ReconScreen(env, back); sc == "audit" -> AuditScreen(env, back)
                sc == "profiles" -> ProfilesScreen(env, back) { ownerKey = app.owner + "/" + app.reg.activePid; screen = null; tab = Tab.HOME }
                sc == "backup" -> BackupScreen(env, back, onRestoreFile = { restoreJson = it; showCloud = true }, onCloud = { showCloud = true })
                sc == "update" -> UpdateScreen(env, back); sc == "security" -> SecurityScreen(env, back); sc == "salary" -> SalaryScreen(env, back)
                sc.startsWith("acc:") -> AccountDetailScreen(env, sc.removePrefix("acc:")) { screen = null }
                else -> screen = null
            } else when (tab) {
                Tab.HOME -> HomeTab(ledger, budgets, settings = settings, simple = settings["simple_mode"] == "1", onAll = { tab = Tab.OPS }, onAddAcc = { addAcc = true },
                    onSync = { if (app.isLinked && app.reg.syncEnabled) dev.masroofy.app.sync.SyncScheduler.kick(act, 0) else showCloud = true },
                    onOpen = { screen = it }, onAdd = { sheet = SheetRequest(it) })
                Tab.ACCOUNTS -> AccountsTab(ledger, onQuick = { k, id -> sheet = SheetRequest(k, id) }, onAdd = { addAcc = true }, onDetail = { screen = "acc:$it" })
                Tab.OPS -> OpsTab(ledger, onOpen = { editTx = it }, onDelete = { id ->
                    val t = ledger.txs.firstOrNull { it.id == id }
                    scope.launch {
                        repo.deleteTx(id)
                        snack.showSnackbar(if (t != null && t.type == TxType.OUT) "اتحذفت وردّت ${fmt(t.egp)} ج.م على حسابك. تقدر تسترجعها من سجل العمليات والمحذوفات."
                        else if (t != null && t.type == TxType.IN) "اتحذفت واتخصم ${fmt(t.egp)} ج.م من حسابك." else "اتحذفت. تقدر تسترجعها من سجل العمليات والمحذوفات.")
                    } })
                Tab.REPORTS -> ReportsTab(ledger)
                Tab.MORE -> MoreTab(act, app, onCloud = { showCloud = true }, onSync = { if (app.isLinked && app.reg.syncEnabled) dev.masroofy.app.sync.SyncScheduler.kick(act, 0) else showCloud = true }, onOpen = { screen = it })
            }
        }
    }
    editTx?.let { t -> TxEditDialog(env, t) { editTx = null } }
    sheet?.let { req ->
        TxSheet(ledger, req, outCats = env.outCats(), inCats = env.inCats(), budgets = budgets,
            onAddCategory = { k, n -> scope.launch { runCatching { repo.addCategory(k, n) }.onFailure { snack.showSnackbar(it.message ?: "تعذر إضافة البند") } } },
            onDismiss = { sheet = null }, onSave = { txs ->
            scope.launch {
                runCatching { repo.addTxs(txs) }.onSuccess {
                    sheet = null
                    val r = snack.showSnackbar("اتحفظت على جهازك", actionLabel = "تراجع", withDismissAction = true, duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) { txs.forEach { repo.deleteTx(it.id) }; snack.showSnackbar("اتشالت — رجعت زي ما كانت") }
                }.onFailure { snack.showSnackbar(it.message ?: "تعذر الحفظ") }
            }
        })
    }
    if (showCloud) AccountScreen(act, app, initialJson = restoreJson, onLinked = { ownerKey = app.owner + "/" + app.reg.activePid; (act as? dev.masroofy.app.MainActivity)?.restartListen() }) { showCloud = false; restoreJson = null }
    if (addAcc) AddAccountDialog(onDismiss = { addAcc = false }) { n, t, o, u, k -> scope.launch { runCatching { repo.addAccount(n, t, o, u, k) }.onSuccess { addAcc = false }.onFailure { snack.showSnackbar(it.message ?: "تعذر الحفظ") } } }
}

/** الرئيسية: الإجمالي ← صرفت/دخل/تحويل ← الدخل/المصروف/الادخار ← الحسابات ← الذهب (بالجرام) ← حاجات معايا ← الديون والأمانات والجمعيات ← التحليل الذكي ← آخر العمليات. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HomeTab(l: Ledger, budgets: Map<String, Double>, settings: Map<String, String> = emptyMap(), simple: Boolean = false, onAll: () -> Unit = {}, onAddAcc: () -> Unit = {},
                                onSync: () -> Unit = {}, onOpen: (String) -> Unit = {}, onAdd: (TxKind) -> Unit = {}) {
    val f = l.flow()
    val notes = remember(l.txs.size, budgets, l.accounts.size) { Insights.forLedger(l, budgets) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) { if (refreshing) { onSync(); kotlinx.coroutines.delay(3000); refreshing = false } }
    val money = l.accounts.filter { !it.archived && it.unit == "EGP" }
    val golds = l.accounts.filter { !it.archived && it.unit == "g" }
    val held = heldCount(settings)
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface))).padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("الإجمالي", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("${fmt(l.holdTotal())} ج.م", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("مجموع فلوسك في كل الحسابات", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MiniStat("السيولة المتاحة", fmt(l.liquidMine()), Ink.income)
                            MiniStat("لدى الغير", fmt(l.heldWithOthers()), Ink.transfer)
                            MiniStat("صافي الثروة", fmt(l.netWorth()), MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val cp = PaddingValues(horizontal = 6.dp)
                val ts = MaterialTheme.typography.titleMedium
                Button({ onAdd(TxKind.EXPENSE) }, Modifier.weight(1f).heightIn(min = 64.dp), contentPadding = cp) { Icon(Icons.Filled.Remove, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text("صرفت", style = ts, maxLines = 1, softWrap = false) }
                FilledTonalButton({ onAdd(TxKind.INCOME) }, Modifier.weight(1f).heightIn(min = 64.dp), contentPadding = cp) { Icon(Icons.Filled.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text("دخل", style = ts, maxLines = 1, softWrap = false) }
                FilledTonalButton({ onAdd(TxKind.TRANSFER) }, Modifier.weight(1f).heightIn(min = 64.dp), contentPadding = cp) { Icon(Icons.Filled.SwapHoriz, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text("تحويل", style = ts, maxLines = 1, softWrap = false) }
            } }
            if (!simple) item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("الدخل", fmt(f.income), Ink.income, Ink.incomeBg, Modifier.weight(1f))
                StatCard("المصروف", fmt(f.expense), Ink.expense, Ink.expenseBg, Modifier.weight(1f))
                StatCard("الادخار", "${f.savingPct}%", Ink.transfer, Ink.transferBg, Modifier.weight(1f))
            } }
            item { SectionTitle("الحسابات", Icons.Filled.AccountBalanceWallet, MaterialTheme.colorScheme.secondary, action = { TextButton(onAddAcc) { Text("إضافة", style = MaterialTheme.typography.titleMedium) } }) }
            item {
                GroupCard(Ink.neutralBg) {
                    if (money.isEmpty()) Text("مفيش حسابات لسه. دوس إضافة وابدأ بحساب واحد.", style = MaterialTheme.typography.bodyLarge)
                    money.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val bal = l.balance(a)
                        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { onOpen("acc:" + a.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.titleLarge)
                                Text(typeLabel(a), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${fmt(bal)} ج.م", style = MaterialTheme.typography.titleLarge, color = if (bal < 0) Ink.expense else Ink.income)
                            Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (!simple && golds.isNotEmpty()) {
                item { SectionTitle("الذهب (بالجرام)", Icons.Filled.Star, Ink.jam) }
                item { GroupCard(Ink.jamBg) {
                    golds.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val g = l.balance(a)
                        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { onOpen("acc:" + a.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.titleLarge)
                                Text("عيار " + a.karat, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${fmt(g)} جرام", style = MaterialTheme.typography.titleLarge, color = Ink.jam)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("إجمالي الذهب: ${fmt(l.goldGrams())} جرام", style = MaterialTheme.typography.titleMedium, color = Ink.jam)
                } }
            }
            item { SectionTitle("الديون والأمانات والجمعيات", Icons.Filled.Handshake, MaterialTheme.colorScheme.tertiary) }
            item { GroupCard(Ink.transferBg) {
                MoneyRow("الديون", "ليا ${fmt(l.owedToMe())} · عليّا ${fmt(l.iOwe())}", Ink.expense) { onOpen("debts") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MoneyRow("الأمانات", "عندي ${fmt(l.trustLeftTotal())} · عند غيري ${fmt(l.trustAsideTotal())}", Ink.transfer) { onOpen("trusts") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MoneyRow("الجمعيات", "${fmt(l.jamsNet)} ج.م", if (l.jamsNet < 0) Ink.expense else Ink.income) { onOpen("jams") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MoneyRow("حاجات معايا", if (held == 0) "حاجات شايلها لناس تانية — دوس تضيف" else "$held حاجة شايلها لناس تانية", Ink.tool) { onOpen("held") }
            } }
            if (!simple) {
                item { SectionTitle("التحليل الذكي", Icons.Filled.Lightbulb, Ink.info, action = { TextButton({ onOpen("insights") }) { Text("الكل", style = MaterialTheme.typography.titleMedium) } }) }
                item { InsightCard(notes, max = 4, onMore = { onOpen("insights") }) }
            }
            if (!simple) {
                item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { SectionTitle("آخر العمليات", Icons.Filled.ReceiptLong, MaterialTheme.colorScheme.onSurfaceVariant, action = { TextButton(onAll) { Text("الكل", style = MaterialTheme.typography.titleMedium) } }) } }
                items(l.txs.sortedByDescending { it.ts }.take(5)) { TxRow(l, it, null) }
            }
        }
    }
}

private fun typeLabel(a: Account) = when (a.type) {
    AccountType.CASH -> "كاش"; AccountType.BANK -> "بنك"; AccountType.WALLET -> "محفظة"
    AccountType.GOLD -> "ذهب " + a.karat; AccountType.FX -> "عملة أجنبية"; AccountType.WITHP -> "لدى الغير"; else -> "حساب"
}
private fun unitLabel(a: Account) = if (a.unit == "EGP") "ج.م" else if (a.unit == "g") "جرام" else a.unit

@Composable private fun MoneyRow(title: String, sub: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { onClick() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = color)
        }
        Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun StatCard(title: String, value: String, color: androidx.compose.ui.graphics.Color, bg: androidx.compose.ui.graphics.Color, m: Modifier) =
    Card(m, colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, color = color)
        }
    }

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
                        Column { Text(a.name, style = MaterialTheme.typography.titleMedium); Text(a.type.key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text("${fmt(l.balance(a))} ${if (a.unit == "EGP") "ج.م" else a.unit}", style = MaterialTheme.typography.titleMedium,
                            color = if (l.balance(a) < 0) Ink.expense else Ink.income)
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
    val tint = when (t.type) { TxType.IN -> Ink.income; TxType.OUT -> Ink.expense; TxType.MOVE -> Ink.transfer; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    Card(Modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clickable { onOpen(t) } else Modifier), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 34.dp).background(tint, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(t.ts.replace('T', ' ') + (a?.let { " • " + it.name } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text((if (t.type == TxType.MOVE) "" else if (t.sign > 0) "+" else "−") + fmt(t.amt), style = MaterialTheme.typography.titleMedium, color = tint)
            if (onDelete != null) IconButton({ onDelete(t.id) }) { Icon(Icons.Filled.Delete, "حذف") }
        }
    }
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

private data class Tool(val key: String, val name: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: androidx.compose.ui.graphics.Color)

@Composable private fun MoreTab(act: androidx.fragment.app.FragmentActivity, app: MasroofyApp, onCloud: () -> Unit, onSync: () -> Unit, onOpen: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf(app.pins.biometricEnabled) }
    val user = remember { dev.masroofy.app.cloud.Cloud.user(act) }
    val all = listOf(
        Tool("debts", "الديون", Icons.Filled.Handshake, Ink.debt),
        Tool("trusts", "الأمانات", Icons.Filled.Shield, Ink.trust),
        Tool("jams", "الجمعيات", Icons.Filled.Groups, Ink.jam),
        Tool("bills", "الفواتير", Icons.Filled.Receipt, Ink.bill),
        Tool("goals", "الأهداف", Icons.Filled.Flag, Ink.goal),
        Tool("invs", "الاستثمارات", Icons.Filled.TrendingUp, Ink.invest),
        Tool("prices", "الأسعار", Icons.Filled.Paid, Ink.zakat),
        Tool("salary", "الراتب", Icons.Filled.Payments, Ink.tool),
        Tool("budgets", "الميزانيات", Icons.Filled.PieChart, Ink.income),
        Tool("calendar", "التقويم", Icons.Filled.CalendarMonth, Ink.transfer),
        Tool("alerts", "التنبيهات", Icons.Filled.Notifications, Ink.warn),
        Tool("zakat", "الزكاة", Icons.Filled.VolunteerActivism, Ink.zakat),
        Tool("assistant", "المساعد", Icons.Filled.SmartToy, Ink.info),
        Tool("insights", "التحليل", Icons.Filled.Lightbulb, Ink.info)
    )
    val tools = all.filter { q.isBlank() || it.name.contains(q) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth().clickable { onOpen("profile") }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                        Text((user?.email?.firstOrNull()?.uppercase() ?: "م"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(user?.email ?: "مش مسجّل دخول", style = MaterialTheme.typography.titleMedium)
                        Text(if (app.isLinked) "الإعدادات والأمان والمزامنة" else "بياناتك على الجهاز — اضغط للدخول", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Filled.Settings, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { OutlinedTextField(q, { q = it }, label = { Text("ابحث في الإعدادات") }, singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth()) }
        if (q.isBlank()) {
            item { SectionTitle("الأمان", Icons.Filled.Lock, Ink.expense) }
            item { GroupCard(Ink.expenseBg) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("فتح بالبصمة", style = MaterialTheme.typography.titleMedium); Text("بصمة الإصبع بس", style = MaterialTheme.typography.bodySmall) }
                    Switch(bio, { v ->
                        if (!v) { app.pins.biometricEnabled = false; bio = false }
                        else dev.masroofy.app.security.Biometric.prompt(act, "تأكيد تفعيل البصمة", { app.pins.biometricEnabled = true; bio = true })
                    }, enabled = dev.masroofy.app.security.Biometric.available(act))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow("الرقم السري وتغيير كلمة السر", "حماية فتح التطبيق", Icons.Filled.Password, Ink.expense) { onOpen("profile") }
            } }
            item { SectionTitle("البيانات", Icons.Filled.Storage, Ink.tool) }
            item { GroupCard(Ink.toolBg) {
                SettingsRow("نسخة احتياطية / استيراد", "ملف JSON أو نسخة من السحابة", Icons.Filled.Backup, Ink.tool) { onOpen("backup") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow("الملفات الشخصية", "أكتر من ملف بحسابات منفصلة", Icons.Filled.Person, Ink.tool) { onOpen("profiles") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow("بنود الدخل والمصروف", "زوّد أو اخفي بند", Icons.Filled.Category, Ink.tool) { onOpen("cats") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow("جرد الحسابات", "تطابق أرصدتك الحقيقية", Icons.Filled.FactCheck, Ink.tool) { onOpen("recon") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow("سجل العمليات والمحذوفات", "رجّع أي حركة اتحذفت", Icons.Filled.History, Ink.tool) { onOpen("audit") }
            } }
            item { SectionTitle("المزامنة والحساب", Icons.Filled.Cloud, Ink.transfer) }
            item { GroupCard(Ink.transferBg) {
                SettingsRow("الحساب والمزامنة", if (app.reg.lastOk > 0) "آخر مزامنة " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(app.reg.lastOk)) else "لسه ما اتزامنش", Icons.Filled.Cloud, Ink.transfer) { onCloud() }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow("مزامنة الآن", "اسحب لتحت في الرئيسية برضه بيزامن", Icons.Filled.Sync, Ink.transfer) { onSync() }
            } }
            item { SectionTitle("التطبيق", Icons.Filled.PhoneAndroid, MaterialTheme.colorScheme.onSurfaceVariant) }
            item { GroupCard(Ink.neutralBg) {
                SettingsRow("تحديث التطبيق", "الإصدار " + dev.masroofy.app.BuildConfig.VERSION_NAME, Icons.Filled.SystemUpdate, MaterialTheme.colorScheme.onSurfaceVariant) { onOpen("update") }
            } }
        }
        item { SectionTitle(if (q.isBlank()) "أدوات مالية" else "نتايج البحث", Icons.Filled.Apps, Ink.jam) }
        items(tools.chunked(3).toList()) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t -> QuickTile(t.name, t.icon, t.color, { onOpen(t.key) }, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.masroofy.app.MasroofyApp
import dev.masroofy.core.*
import kotlinx.coroutines.launch

private enum class Tab(val label: String) { HOME("الرئيسية"), OPS("العمليات"), REPORTS("التقارير"), SETTINGS("الإعدادات") }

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
                    Icon(when (t) { Tab.HOME -> Icons.Filled.Home; Tab.OPS -> Icons.Filled.SwapVert; Tab.REPORTS -> Icons.Filled.BarChart; Tab.SETTINGS -> Icons.Filled.Settings }, null)
                })
            } } },
        floatingActionButton = { if (screen == null) FloatingActionButton(onClick = { if (ledger.accounts.none { !it.archived }) { addAcc = true; tab = Tab.HOME } else sheet = SheetRequest(TxKind.EXPENSE) },
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Filled.Add, "إضافة") } }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val sc = screen
            if (sc != null) when {
                sc == "debts" -> DebtsScreen(env, back); sc == "trusts" -> TrustsScreen(env, back); sc == "jams" -> JamsScreen(env, back)
                sc == "bills" -> BillsScreen(env, back); sc == "goals" -> GoalsScreen(env, back)
                sc == "invs" -> InvestScreen(env, back) { screen = "prices" }; sc == "prices" -> PricesScreen(env, back)
                sc == "budgets" -> BudgetsScreen(env, back); sc == "cats" -> CategoriesScreen(env, back)
                sc == "alerts" -> AlertsScreen(env, back) { screen = "calendar" }; sc == "calendar" -> CalendarScreen(env, back)
                sc == "insights" -> InsightsScreen(env, back) { screen = "assistant" }
                sc == "held" -> HeldScreen(env, back); sc == "sections" -> SectionsScreen(env, back); sc == "tools" -> ToolsHubScreen(env, back) { screen = it }
                sc == "assets" -> AssetsHubScreen(env, back) { screen = it }
                sc == "zakat" -> ZakatScreen(env, back) { screen = "prices" }; sc == "assistant" -> AssistantScreen(env, back)
                sc == "recon" -> ReconScreen(env, back); sc == "audit" -> AuditScreen(env, back)
                sc == "profiles" -> ProfilesScreen(env, back) { ownerKey = app.owner + "/" + app.reg.activePid; screen = null; tab = Tab.HOME }
                sc == "backup" -> BackupScreen(env, back, onRestoreFile = { restoreJson = it; showCloud = true }, onCloud = { showCloud = true })
                sc == "update" -> UpdateScreen(env, back); sc == "security" -> SecurityScreen(env, back); sc == "salary" -> SalaryScreen(env, back)
                sc == "settings" -> SettingsGroupScreen(env, back, onOpen = { screen = it }, onCloud = { showCloud = true })
                sc == "share" -> ShareScreen(env, back)
                sc.startsWith("acc:") -> AccountDetailScreen(env, sc.removePrefix("acc:")) { screen = null }
                else -> screen = null
            } else when (tab) {
                Tab.HOME -> HomeTab(ledger, budgets, settings = settings, simple = settings["simple_mode"] == "1", onAddAcc = { addAcc = true },
                    onSync = { if (app.isLinked && app.reg.syncEnabled) dev.masroofy.app.sync.SyncScheduler.kick(act, 0) else showCloud = true },
                    onOpen = { screen = it }, onAdd = { k, id -> sheet = SheetRequest(k, id) })
                Tab.OPS -> OpsTab(ledger, onOpen = { editTx = it })
                Tab.REPORTS -> ReportsTab(ledger)
                Tab.SETTINGS -> SettingsTab(env, onOpen = { screen = it }, onCloud = { showCloud = true },
                    onSignedOut = { ownerKey = app.owner + "/" + app.reg.activePid; screen = null; tab = Tab.HOME })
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

/** الرئيسية المختصرة: الإجمالي، ودخل/مصروف/ادخار الشهر، وزوّد/قلّل/حوّل، وحساباتي بأرصدتها،
 *  وبعدهم صف واحد لكل قسم مفعّل (من المزيد ← أقسام الرئيسية) بيفتح شاشته. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HomeTab(l: Ledger, budgets: Map<String, Double>, settings: Map<String, String> = emptyMap(), simple: Boolean = false, onAddAcc: () -> Unit = {},
                                onSync: () -> Unit = {}, onOpen: (String) -> Unit = {}, onAdd: (TxKind, String) -> Unit = { _, _ -> }) {
    val f = l.flow()
    var refreshing by remember { mutableStateOf(false) }
    /* فحص تحديث التطبيق مرة عند فتح الرئيسية: لو فيه جديد بيظهر زرار تحديث فوق على طول */
    var upd by remember { mutableStateOf<dev.masroofy.app.Updater.Info?>(null) }
    LaunchedEffect(Unit) {
        if (dev.masroofy.app.Updater.enabled) upd = runCatching { dev.masroofy.app.Updater.check().getOrNull() }.getOrNull()
    }
    var actAcc by remember { mutableStateOf<Account?>(null) }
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
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MiniStat("دخل الشهر", fmt(f.income), Ink.income)
                            MiniStat("مصروف الشهر", fmt(f.expense), Ink.expense)
                            MiniStat("الادخار", "${f.savingPct}%", Ink.transfer)
                        }
                    }
                }
            }
            upd?.let { u ->
                item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("في نسخة جديدة: " + u.versionName, style = MaterialTheme.typography.titleSmall)
                            Text("التحديث بيتم من جوه التطبيق — اضغط وخلاص.", style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { onOpen("update") }, modifier = Modifier.fillMaxWidth()) { Text("تحديث التطبيق") }
                        }
                    }
                }
            }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val cp = PaddingValues(horizontal = 6.dp)
                val ts = MaterialTheme.typography.titleMedium
                Button({ onAdd(TxKind.INCOME, "") }, Modifier.weight(1f).heightIn(min = 64.dp), contentPadding = cp) { Icon(Icons.Filled.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text("زوّد", style = ts, maxLines = 1, softWrap = false) }
                FilledTonalButton({ onAdd(TxKind.EXPENSE, "") }, Modifier.weight(1f).heightIn(min = 64.dp), contentPadding = cp) { Icon(Icons.Filled.Remove, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text("قلّل", style = ts, maxLines = 1, softWrap = false) }
                FilledTonalButton({ onAdd(TxKind.TRANSFER, "") }, Modifier.weight(1f).heightIn(min = 64.dp), contentPadding = cp) { Icon(Icons.Filled.SwapHoriz, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text("حوّل", style = ts, maxLines = 1, softWrap = false) }
            } }
            item { SectionTitle("حساباتي", Icons.Filled.AccountBalanceWallet, MaterialTheme.colorScheme.secondary) }
            item {
                GroupCard(Ink.neutralBg) {
                    if (money.isEmpty()) Text("مفيش حسابات لسه. دوس إضافة حساب تحت.", style = MaterialTheme.typography.bodyLarge)
                    money.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val bal = l.balance(a)
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { actAcc = a }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.titleLarge)
                                Text(typeLabel(a), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${fmt(bal)} ج.م", style = MaterialTheme.typography.titleLarge, color = if (bal < 0) Ink.expense else Ink.income)
                            Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (golds.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        golds.forEach { a ->
                            val g = l.balance(a)
                            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpen("acc:" + a.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(a.name, style = MaterialTheme.typography.titleLarge)
                                    Text("ذهب · عيار " + a.karat, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${fmt(g)} جرام", style = MaterialTheme.typography.titleLarge, color = Ink.jam)
                                Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onAddAcc() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("إضافة حساب", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
            // كل قسم بيظهر مرة واحدة بس: اللي هنا مبيتكررش في المزيد، واللي بيتقفل من الإعدادات بيلاقيه هناك.
            HOME_SECTIONS.filter { sectionOn(settings, it.key) && (!simple || it.key == "assets") }.forEach { s ->
                item { GroupCard(sectionBg(s.key)) {
                    MoneyRow(s.title, if (s.key == "assets") "ليا ${fmt(l.owedToMe())} · عليّا ${fmt(l.iOwe())} · أمانات ${fmt(l.trustLeftTotal())} · حاجات معايا $held" else s.sub, sectionColor(s.key)) { onOpen(s.key) }
                } }
            }
        }
    }
    actAcc?.let { a ->
        AlertDialog(onDismissRequest = { actAcc = null }, title = { Text(a.name + " · " + fmt(l.balance(a)) + " " + unitLabel(a)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("عايز تعمل إيه في الحساب ده؟", style = MaterialTheme.typography.bodyLarge)
                Button({ actAcc = null; onAdd(TxKind.INCOME, a.id) }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("زوّد", style = MaterialTheme.typography.titleMedium) }
                Button({ actAcc = null; onAdd(TxKind.EXPENSE, a.id) }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Icon(Icons.Filled.Remove, null); Spacer(Modifier.width(8.dp)); Text("قلّل", style = MaterialTheme.typography.titleMedium) }
                Button({ actAcc = null; onAdd(TxKind.TRANSFER, a.id) }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Icon(Icons.Filled.SwapHoriz, null); Spacer(Modifier.width(8.dp)); Text("حوّل منه", style = MaterialTheme.typography.titleMedium) }
                OutlinedButton({ actAcc = null; onOpen("acc:" + a.id) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("كشف الحساب", style = MaterialTheme.typography.titleMedium) }
            } },
            confirmButton = { TextButton({ actAcc = null }) { Text("إلغاء") } })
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

@Composable internal fun OpsTab(l: Ledger, onOpen: (Tx) -> Unit) {
    var q by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { OutlinedTextField(q, { q = it }, label = { Text("بحث في العمليات") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        items(l.txs.sortedByDescending { it.ts }.filter { q.isBlank() || (it.note + it.cat + txTitle(l, it)).contains(q, true) }, key = { it.id }) { TxRow(l, it, onOpen) }
    }
}

@Composable private fun TxRow(l: Ledger, t: Tx, onOpen: ((Tx) -> Unit)? = null) {
    val a = l.accounts.firstOrNull { it.id == t.acc }
    val title = txTitle(l, t)
    val tag = txTag(t)
    val tint = when (t.type) {
        TxType.IN, TxType.TRUST_IN -> Ink.income
        TxType.OUT, TxType.TRUST_OUT -> Ink.expense
        TxType.MOVE -> Ink.transfer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accName = a?.name ?: if (t.acc.isEmpty()) "معايا (مش في حساب)" else "حساب محذوف"
    val note = t.note.trim().takeIf { it.isNotEmpty() && it != title }
    val sub = accName + " · " + txTimeAr(t.ts)
    Card(Modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clickable { onOpen(t) } else Modifier), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 34.dp).background(tint, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (tag.isNotEmpty()) Text(tag, style = MaterialTheme.typography.labelSmall, color = tint,
                        modifier = Modifier.background(tint.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text((if (t.type == TxType.MOVE) "" else if (t.sign > 0) "+" else "−") + fmt(t.amt), style = MaterialTheme.typography.titleMedium, color = tint)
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

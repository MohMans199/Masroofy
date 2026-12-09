package dev.masroofy.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.masroofy.app.MasroofyApp
import dev.masroofy.app.Updater
import dev.masroofy.app.cloud.Cloud
import dev.masroofy.app.data.LocalBackup
import dev.masroofy.app.sync.SyncScheduler
import dev.masroofy.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun ago(t: Long): String = if (t <= 0) "لسه ما اتزامنش" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(t))

/**
 * الحساب والمزامنة: ربط الجهاز بنفس حساب الموقع (جوجل/بريد). بعد الربط: أي تعديل هنا يظهر في الموقع وأي تعديل في الموقع يظهر هنا تلقائيًا.
 * + استيراد (قراءة فقط من المصدر): من السحابة / نسخة مشفّرة / ملف JSON، كل الملفات الشخصية، مع معاينة ومقارنة ونسخة أمان.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AccountScreen(act: Activity, app: MasroofyApp, initialJson: String? = null, onLinked: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope(); val reg = app.reg
    val repo = remember { app.openRepo() }
    val pending by repo.pendingSync.collectAsStateWithLifecycle(initialValue = 0)
    val openConflicts by repo.conflicts.collectAsStateWithLifecycle(initialValue = emptyList())
    var user by remember { mutableStateOf(Cloud.user(act)) }
    var tick by remember { mutableIntStateOf(0) }
    var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var msg by remember { mutableStateOf("") }
    var cloudPrev by remember { mutableStateOf<List<ProfileSnapshot>?>(null) }
    var toImport by remember { mutableStateOf<List<ProfileSnapshot>?>(initialJson?.let { runCatching { Snapshots.fromBackupJson(it) }.getOrNull() }) }
    var backups by remember { mutableStateOf<List<Map<String, Any?>>?>(null) }; var picked by remember { mutableStateOf<Map<String, Any?>?>(null) }; var bpw by remember { mutableStateOf("") }
    val refreshKey = tick
    val available = remember { Cloud.available(act) }
    val linked = app.isLinked && user?.uid == app.owner && reg.syncEnabled && refreshKey >= 0

    fun run(block: suspend () -> Unit) { scope.launch { busy = true; msg = ""; try { block() } catch (e: Exception) { msg = e.message ?: "حصل خطأ" } finally { busy = false; tick++ } } }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run { val txt = withContext(Dispatchers.IO) { act.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
            toImport = Snapshots.fromBackupJson(txt) } }

    fun doImport(snaps: List<ProfileSnapshot>) = run {
        val safety = withContext(Dispatchers.IO) { LocalBackup.write(app, "pre-import") }
        val sb = StringBuilder("نسخة أمان: ${safety.name}\n")
        for (s in snaps) {
            val (list, gone) = reg.profiles(app.owner)
            if (list.none { it["id"] == s.id }) { reg.setProfiles(app.owner, list + linkedMapOf<String, Any?>("id" to s.id, "name" to s.name, "pin" to null, "plen" to 0), gone - s.id); app.dbFor("main").sync().enqueue(dev.masroofy.app.data.SyncOpEntity(docKey = "profiles", op = "sync", payload = "")) }
            val r = app.openRepo(s.id).importSnapshot(s)
            val after = withContext(Dispatchers.IO) { Snapshots.preview(LocalBackup.snapshot(app, s.id)) }
            val diff = Snapshots.diff(Snapshots.preview(s), after)
            sb.append("• ${r.profile}: ${r.accounts} حساب، ${r.txs} حركة جديدة (${r.skippedExisting} موجودة قبل كده)، ${r.debts} دين، ${r.trusts} أمانة، ${r.jams} جمعية، ${r.goals} هدف، ${r.bills} فاتورة، ${r.invs} استثمار\n")
            sb.append(if (diff.isEmpty()) "  ✓ الأرصدة وعدد السجلات مطابقة للمصدر\n" else "  ⚠ فروق عن المصدر (طبيعي لو كان عندك بيانات قبل الاستيراد): ${diff.take(4).joinToString("، ")}\n")
        }
        msg = sb.toString(); toImport = null; cloudPrev = null
        if (linked) SyncScheduler.kick(act, 1)
    }

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("الحساب والمزامنة", style = MaterialTheme.typography.titleLarge)
            Text("التطبيق شغال بدون نت دايمًا. الربط بحسابك بيخلي الموقع والتطبيق يشوفوا نفس البيانات ويتحدّثوا تلقائيًا.", style = MaterialTheme.typography.bodySmall)

            if (!available) Card { Text("الربط السحابي مش متاح في البناء ده: ملف google-services.json مش موجود. اتبع SETUP.md (خطوة تسجيل تطبيق Android وSHA-1) وابني تاني. كل وظائف الحسابات والحركات والاستيراد من ملف شغالة بدونه.", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
            else if (user == null) {
                Button({ run { Cloud.signInGoogle(act).onSuccess { user = it }.onFailure { msg = it.message ?: "فشل دخول جوجل" } } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("الدخول بحساب جوجل (نفس حساب الموقع)") }
                OutlinedTextField(email, { email = it.trim() }, label = { Text("أو البريد الإلكتروني") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(pass, { pass = it }, label = { Text("كلمة المرور") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedButton({ run { Cloud.signInEmail(act, email, pass, false).onSuccess { user = it }.onFailure { msg = "تعذر الدخول: " + (it.message ?: "") } } }, enabled = !busy && email.isNotBlank() && pass.length >= 6, modifier = Modifier.fillMaxWidth()) { Text("دخول بالبريد") }
            } else if (!linked) {
                Text("داخل بـ: ${user?.email ?: user?.uid}")
                Text(if (app.isLinked && user?.uid != app.owner) "تنبيه: الجهاز مربوط بحساب تاني. الربط بالحساب ده هيفتح بيانات الحساب ده فقط، وبيانات الحساب التاني هتفضل محفوظة ومفصولة على الجهاز." else "هنأخد نسخة أمان من بيانات الجهاز الأول، وبعدين ندمجها مع بيانات حسابك (مفيش حاجة بتتبدّل أو بتتمسح).", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ run { Cloud.fetchSnapshots(act, user!!.uid).onSuccess { cloudPrev = it; if (it.all { s -> s.txs.isEmpty() && (s.state["accounts"] as List<*>).isEmpty() }) msg = "الحساب ده مفيهوش بيانات في السحابة لسه. لو بتستخدم الموقع بحساب تاني، سجّل خروج وادخل بيه." }.onFailure { msg = "تعذرت القراءة (محتاج نت): " + (it.message ?: "") } } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("شوف اللي في حسابي على السحابة") }
                cloudPrev?.forEach { PreviewCard(Snapshots.preview(it)) }
                Button({ run { withContext(Dispatchers.IO) { LocalBackup.write(app, "pre-link") }; val r = app.linkOwner(user!!.uid); reg.syncEnabled = true; SyncScheduler.kick(act, 0); msg = r; onLinked() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("اربط الجهاز وزامن") }
                TextButton({ Cloud.signOut(act); user = null; cloudPrev = null }) { Text("تسجيل خروج") }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("✓ مربوط بـ ${user?.email ?: user?.uid}", style = MaterialTheme.typography.titleMedium)
                    Text("آخر مزامنة ناجحة: ${ago(reg.lastOk)}"); Text(if (pending == 0) "كل التعديلات اتزامنت" else "في $pending عملية مستنية رفع (بتتزامن أول ما النت يتوفر)")
                    if (reg.lastError.isNotEmpty()) Text("آخر مشكلة: ${reg.lastError}", color = MaterialTheme.colorScheme.error)
                    if (openConflicts.isNotEmpty()) Text("${openConflicts.size} تعارض اتحل تلقائيًا (آخر تعديل كسب) وهو متسجّل للمراجعة.")
                } }
                SignInMethods(act, user?.email ?: "", ::run) { user = Cloud.user(act); tick++ }
                Button({ SyncScheduler.kick(act, 0); msg = "بدأت المزامنة…" }, modifier = Modifier.fillMaxWidth()) { Text("زامن دلوقتي") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("مزامنة تلقائية مع الموقع"); Switch(reg.syncEnabled, { v -> reg.syncEnabled = v; if (!v) app.unlink() else { SyncScheduler.ensurePeriodic(act); SyncScheduler.kick(act, 0) }; tick++ }) }
                TextButton({ app.unlink(); Cloud.signOut(act); user = null; tick++ }) { Text("فصل الحساب (بيانات الجهاز تفضل محفوظة)") }
            }

            if (Updater.enabled) {
                var upd by remember { mutableStateOf<Updater.Info?>(null) }; var updMsg by remember { mutableStateOf("") }
                LaunchedEffect(Unit) { Updater.check().onSuccess { upd = it } }
                upd?.let { u -> Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("في نسخة جديدة: ${u.versionName}", style = MaterialTheme.typography.titleMedium); if (u.notes.isNotBlank()) Text(u.notes)
                    Button({ act.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u.apkUrl))) }, modifier = Modifier.fillMaxWidth()) { Text("نزّل التحديث وثبّته") }
                    Text("بياناتك بتفضل زي ما هي لأن التحديث بيتثبّت فوق النسخة الحالية.", style = MaterialTheme.typography.bodySmall) } } }
            }

            HorizontalDivider()
            Text("استيراد بيانات (بيقرا بس ومش بيكتب في السحابة)", style = MaterialTheme.typography.titleMedium)
            OutlinedButton({ pickFile.launch(arrayOf("application/json", "text/plain", "*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("من ملف JSON صدّرته من الموقع") }
            if (user != null && available) {
                OutlinedButton({ run { Cloud.fetchSnapshots(act, user!!.uid).onSuccess { toImport = it }.onFailure { msg = "تعذرت القراءة (محتاج نت): " + (it.message ?: "") } } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("من السحابة مباشرة (كل الملفات الشخصية)") }
                OutlinedButton({ run { Cloud.listBackups(act, user!!.uid).onSuccess { backups = it; if (it.isEmpty()) msg = "مفيش نسخ احتياطية سحابية. فعّلها من الموقع ← النسخ الاحتياطي." }.onFailure { msg = "تعذرت قراءة النسخ: " + (it.message ?: "") } } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("من نسخة احتياطية مشفّرة") }
            }
            backups?.forEach { m -> TextButton({ picked = m }) { Text("نسخة ${ago((m["at"] as? Number)?.toLong() ?: 0L)} • ${((m["bytes"] as? Number)?.toLong() ?: 0L) / 1024} KB") } }
            picked?.let { m ->
                OutlinedTextField(bpw, { bpw = it }, label = { Text("كلمة سر النسخة الاحتياطية") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button({ run { Cloud.openBackup(act, user!!.uid, m, bpw).onSuccess { toImport = it; picked = null; backups = null; bpw = "" }.onFailure { msg = it.message ?: "تعذر فتح النسخة" } } }, enabled = !busy && bpw.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("افتح وراجع") }
            }
            toImport?.let { snaps ->
                Text("المصدر فيه ${snaps.size} ملف شخصي. راجع الأرصدة قبل ما تأكد:", style = MaterialTheme.typography.labelLarge)
                snaps.forEach { PreviewCard(Snapshots.preview(it)) }
                Button({ doImport(snaps) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("استورد كل الملفات الشخصية") }
                Text("بيتعمل نسخة أمان محلية الأول. الإعادة آمنة: اللي موجود بنفس المعرّف مش بيتكرر.", style = MaterialTheme.typography.bodySmall)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (msg.isNotEmpty()) Text(msg)
        }
    }
}

@Composable private fun PreviewCard(p: Snapshots.Preview) {
    Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("${p.name} (${p.id})", style = MaterialTheme.typography.titleSmall)
        Text("${p.accounts.size} حساب • ${p.txCount} حركة • ${p.counts["debts"]} دين • ${p.counts["trusts"]} أمانة • ${p.counts["jams"]} جمعية • ${p.counts["goals"]} هدف • ${p.counts["bills"]} فاتورة • ${p.counts["invs"]} استثمار • ${p.deletedTxs} محذوفة", style = MaterialTheme.typography.bodySmall)
        if (p.skippedTxs > 0) Text("${p.skippedTxs} حركة بنوع غير معروف مش هتدخل الحسابات (بتتحفظ وتتزامن).", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        p.accounts.forEach { a -> Text("${a.name}: ${fmt(a.balance)} ${if (a.unit == "EGP") "ج.م" else a.unit}", style = MaterialTheme.typography.bodyMedium) }
        if (p.unpriced.isNotEmpty()) Text("لا يوجد سعر لـ: ${p.unpriced.joinToString("، ")} (قيمتها بالجنيه مش محسوبة لحد ما تحدد السعر)", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Text("صافي الثروة بالجنيه: ${fmt(p.netWorth)}", style = MaterialTheme.typography.labelLarge)
    } }
}


/** طرق الدخول لنفس الحساب (نفس الـUID): بنعرض المربوط وبنسمح بإضافة الناقص عشان نفس الشخص يدخل بجوجل أو بالإيميل ويلاقي نفس البيانات. */
@Composable private fun SignInMethods(act: Activity, email: String, run: (suspend () -> Unit) -> Unit, changed: () -> Unit) {
    val prov = Cloud.providers(act); val hasG = "google.com" in prov; val hasP = "password" in prov
    var pass by remember { mutableStateOf("") }; var m by remember { mutableStateOf("") }; var open by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("طرق الدخول لحسابك", style = MaterialTheme.typography.titleMedium)
        Text("البريد: ${email.ifEmpty { "—" }}"); Text("جوجل: " + if (hasG) "مربوط ✓" else "غير مربوط"); Text("بريد وكلمة سر: " + if (hasP) "مربوط ✓" else "غير مربوط")
        if (!hasG) OutlinedButton({ run { Cloud.linkGoogle(act).onSuccess { m = "اتربط جوجل بنفس الحساب."; changed() }.onFailure { m = Cloud.friendly(it) } } }, Modifier.fillMaxWidth()) { Text("اربط حساب جوجل") }
        if (!hasP) { OutlinedButton({ open = !open }, Modifier.fillMaxWidth()) { Text("أضف كلمة سر للدخول بالإيميل") }
            if (open) { OutlinedTextField(pass, { pass = it }, label = { Text("كلمة السر الجديدة (8+ فيها حرف ورقم)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button({ val pr = passwordProblem(pass); if (pr != null) m = pr else run { Cloud.linkPassword(act, email, pass).onSuccess { m = "اتضافت كلمة السر. تقدر تدخل بالإيميل أو جوجل."; pass = ""; open = false; changed() }.onFailure { m = Cloud.friendly(it) } } }, Modifier.fillMaxWidth()) { Text("حفظ") } } }
        if (m.isNotEmpty()) Text(m, style = MaterialTheme.typography.bodySmall)
    } }
}

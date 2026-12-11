package dev.masroofy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.masroofy.app.BuildConfig
import dev.masroofy.app.cloud.Cloud
import dev.masroofy.app.security.Biometric

/**
 * الإعدادات: تلات صفوف بس — الإعدادات (كل حاجة بتتظبط)، المشاركة، والحساب.
 * اللي بيتظبط مرة واحدة عاش جوه «الإعدادات» بدل ما يتفرّع على الشاشة كلها.
 */
@Composable fun SettingsTab(env: Env, onOpen: (String) -> Unit, onCloud: () -> Unit, onSignedOut: () -> Unit, previewEmail: String? = null) {
    val act = env.act
    val user = remember { Cloud.user(act) }
    // previewEmail: بيتستخدم بس في صورة الشاشة اللي بتترسم في البناء (من غير تسجيل دخول حقيقي).
    val email = user?.email ?: previewEmail
    val linked = if (user == null && previewEmail != null) true else env.app.isLinked && user != null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { GroupCard(Ink.neutralBg) {
            SettingsRow("الإعدادات", "المزامنة والتحديث، النسخ الاحتياطي، الأمان، البيانات الشخصية، العرض", Icons.Filled.Settings, Ink.transfer) { onOpen("settings") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("المشاركة", "شارك التطبيق وادعُ صديق", Icons.Filled.Share, Ink.income) { onOpen("share") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("الحساب", if (linked) (email ?: "") + " · بياناتك بتتزامن" else "مش مسجّل دخول — اضغط للدخول", Icons.Filled.Person, MaterialTheme.colorScheme.onSurfaceVariant) { onCloud() }
        } }
    }
}

/** جوه «الإعدادات»: المزامنة والتحديث، النسخ الاحتياطي، الأمان، البيانات الشخصية، والعرض. */
@Composable fun SettingsGroupScreen(env: Env, onBack: () -> Unit, onOpen: (String) -> Unit, onCloud: () -> Unit, previewEmail: String? = null) {
    val app = env.app; val act = env.act
    var tick by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var showData by remember { mutableStateOf(false) }
    var showPw by remember { mutableStateOf(false) }
    var pwEmail by remember { mutableStateOf("") }
    val simple = remember(tick) { env.settings["simple_mode"] == "1" }
    val user = remember(tick) { Cloud.user(act) }
    val linked = if (user == null && previewEmail != null) true else app.isLinked && user != null
    val providers = remember(tick) { Cloud.providers(act) }
    val hasPassword = providers.contains("password")
    val bio = remember(tick) { runCatching { app.pins.biometricEnabled }.getOrDefault(false) }
    val bioOk = Biometric.available(act)
    Page("الإعدادات", onBack) {
        item { SectionTitle("المزامنة والتحديث", Icons.Filled.Sync, Ink.transfer) }
        item { GroupCard(Ink.transferBg) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("مزامنة تلقائية", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (!linked) "سجّل دخول من صف الحساب الأول"
                        else if (app.reg.lastOk > 0) "آخر مزامنة " + agoAr(app.reg.lastOk) + (if (env.pending > 0) " · ${env.pending} تعديل مستني" else "")
                        else "لسه ما اتزامنش",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(app.reg.syncEnabled, { v ->
                    app.reg.syncEnabled = v
                    if (v) { dev.masroofy.app.sync.SyncScheduler.ensurePeriodic(act); dev.masroofy.app.sync.SyncScheduler.kick(act, 0) }
                    tick++
                }, enabled = linked)
            }
            if (linked && app.reg.lastError.isNotEmpty()) Text("آخر مشكلة: " + app.reg.lastError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("زامن دلوقتي", if (linked) "بيرفع تعديلاتك وينزّل الجديد" else "محتاج تسجيل دخول الأول", Icons.Filled.Sync, Ink.transfer) {
                if (linked) { dev.masroofy.app.sync.SyncScheduler.kick(act, 0); env.toast("بيمزامن...") } else onCloud()
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("تحديث التطبيق", "الإصدار الحالي " + BuildConfig.VERSION_NAME, Icons.Filled.SystemUpdate, Ink.transfer) { onOpen("update") }
        } }
        item { SectionTitle("النسخ الاحتياطي", Icons.Filled.Backup, Ink.tool) }
        item { GroupCard(Ink.toolBg) {
            SettingsRow("نسخة احتياطية / استيراد", "ملف JSON أو نسخة من السحابة", Icons.Filled.Backup, Ink.tool) { onOpen("backup") }
        } }
        item { SectionTitle("الأمان", Icons.Filled.Lock, Ink.expense) }
        item { GroupCard(Ink.expenseBg) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("فتح بالبصمة", style = MaterialTheme.typography.titleMedium)
                    Text(if (!bioOk) "مفيش بصمة مسجّلة على الجهاز — سجّل بصمة من إعدادات الهاتف الأول" else "بصمة الإصبع بس. بصمة الوجه مش مفعّلة.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(bio, { v ->
                    if (!v) { runCatching { app.pins.biometricEnabled = false }; tick++ }
                    else Biometric.prompt(act, "تأكيد تفعيل البصمة", { runCatching { app.pins.biometricEnabled = true }; tick++ }, { msg = "البصمة ما اتأكدتش." })
                }, enabled = bioOk)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable { onOpen("security") }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("الرقم السري", style = MaterialTheme.typography.titleMedium); Text("رقم بيحمي فتح التطبيق على الجهاز ده", style = MaterialTheme.typography.bodySmall) }
                Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (linked && hasPassword) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().clickable { showPw = !showPw }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("كلمة سر الحساب", style = MaterialTheme.typography.titleMedium); Text("هنبعتلك لينك تغييرها على إيميلك", style = MaterialTheme.typography.bodySmall) }
                    Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showPw) {
                    OutlinedTextField(pwEmail.ifEmpty { user?.email ?: "" }, { pwEmail = it }, label = { Text("الإيميل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button({ env.run("اتبعت لينك تغيير كلمة السر على إيميلك") { Cloud.resetPassword(act, pwEmail.ifEmpty { user?.email ?: "" }).getOrThrow() } }, Modifier.fillMaxWidth()) { Text("ابعت لينك تغيير كلمة السر") }
                }
            }
        } }
        item { SectionTitle("البيانات الشخصية", Icons.Filled.Storage, Ink.tool) }
        item { GroupCard(Ink.toolBg) {
            SettingsRow("الملفات الشخصية", "أكتر من ملف بحسابات منفصلة", Icons.Filled.Person, Ink.tool) { onOpen("profiles") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("بنود الدخل والمصروف", "زوّد أو اخفي بند", Icons.Filled.Category, Ink.tool) { onOpen("cats") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("التسويات والسجل", "جرد الحسابات وترجيع أي حركة اتحذفت", Icons.Filled.History, Ink.tool) { showData = true }
        } }
        item { SectionTitle("العرض", Icons.Filled.Visibility, Ink.tool) }
        item { GroupCard(Ink.toolBg) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("وضع بسيط", style = MaterialTheme.typography.titleLarge)
                    Text("يخفي التفاصيل ويسيب الأساسيات بس: الإجمالي، صرفت/دخل/تحويل، الحسابات، والديون والأمانات.", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(simple, { v -> env.run { env.repo.putSetting("simple_mode", if (v) "1" else "0") }; tick++ })
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("أقسام الرئيسية", "زوّد أو اخفي قسم من الرئيسية", Icons.Filled.Apps, Ink.jam) { onOpen("sections") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("أدوات مالية", "الأقسام اللي مش على الرئيسية: فواتير، أهداف، ميزانيات...", Icons.Filled.Apps, Ink.jam) { onOpen("tools") }
        } }
        if (msg.isNotEmpty()) item { Text(msg, color = MaterialTheme.colorScheme.error) }
    }
    if (showData) AlertDialog(onDismissRequest = { showData = false }, title = { Text("التسويات والسجل") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ showData = false; onOpen("recon") }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text("جرد الحسابات", style = MaterialTheme.typography.titleMedium) }
            Button({ showData = false; onOpen("audit") }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text("سجل العمليات والمحذوفات", style = MaterialTheme.typography.titleMedium) }
        } },
        confirmButton = { TextButton({ showData = false }) { Text("إغلاق") } })
}

/** المشاركة: شارك التطبيق وادعُ صديق. */
@Composable fun ShareScreen(env: Env, onBack: () -> Unit) {
    val act = env.act
    Page("المشاركة", onBack) {
        item { GroupCard(Ink.incomeBg) {
            SettingsRow("شارك التطبيق", "ابعت لينك التطبيق لأي حد", Icons.Filled.Share, Ink.income) { shareApp(act) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("ادعُ صديق", "دعوة منك مع لينك التحميل", Icons.Filled.PersonAdd, Ink.income) { inviteFriend(act) }
        } }
    }
}

/** صف إعداد: أيقونة بلون + عنوان + شرح + سهم. */
@Composable fun SettingsRow(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color = Color.Unspecified, onClick: () -> Unit) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** وقت المزامنة بالعربي: من كام دقيقة/ساعة/يوم. */
internal fun agoAr(t: Long, now: Long = System.currentTimeMillis()): String {
    if (t <= 0) return "لسه ما اتزامنش"
    val m = (now - t) / 60000L
    return when {
        m < 1 -> "دلوقتي"
        m < 60 -> "من $m دقيقة"
        m < 1440 -> "من ${m / 60} ساعة"
        else -> "من ${m / 1440} يوم"
    }
}

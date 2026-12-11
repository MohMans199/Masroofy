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
 * الإعدادات: مكان واحد لكل حاجة بتتظبط مرة — الحساب، المزامنة والتحديث، الأمان، البيانات،
 * أقسام الرئيسية، الأدوات، والمشاركة. كل حاجة هنا مذكورة مرة واحدة بس، ومفيش شاشة تانية بتكررها.
 */
@Composable fun SettingsTab(env: Env, onOpen: (String) -> Unit, onCloud: () -> Unit, onSignedOut: () -> Unit, previewEmail: String? = null) {
    val app = env.app; val act = env.act
    var tick by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var confirmOut by remember { mutableStateOf(false) }
    var showPw by remember { mutableStateOf(false) }
    var showData by remember { mutableStateOf(false) }
    val simple = remember(tick) { env.settings["simple_mode"] == "1" }
    var pwEmail by remember { mutableStateOf("") }
    val user = remember(tick) { Cloud.user(act) }
    // previewEmail: بيتستخدم بس في صورة الشاشة اللي بتترسم في البناء (من غير تسجيل دخول حقيقي).
    val email = user?.email ?: previewEmail
    val linked = if (user == null && previewEmail != null) true else app.isLinked && user != null
    val providers = remember(tick) { Cloud.providers(act) }
    val hasPassword = providers.contains("password")
    val bio = remember(tick) { runCatching { app.pins.biometricEnabled }.getOrDefault(false) }
    val bioOk = Biometric.available(act)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth().clickable { onCloud() }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Text((email?.firstOrNull()?.uppercase() ?: "م"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(email ?: "مش مسجّل دخول", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (linked) "بياناتك بتتزامن مع الموقع" else "بياناتك على الجهاز ده بس — اضغط للدخول", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // مزامنة وتحديث: كل حاجة ليها علاقة برفع/تنزيل البيانات أو بنسخة التطبيق، في مكان واحد.
        item { SectionTitle("المزامنة والتحديث", Icons.Filled.Sync, Ink.transfer) }
        item { GroupCard(Ink.transferBg) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("مزامنة تلقائية", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (!linked) "سجّل دخول من الكارت فوق الأول"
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
        item { SectionTitle("العرض", Icons.Filled.Visibility, Ink.tool) }
        item { GroupCard(Ink.toolBg) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("وضع بسيط", style = MaterialTheme.typography.titleLarge)
                    Text("يخفي التفاصيل ويسيب الأساسيات بس: الإجمالي، صرفت/دخل/تحويل، الحسابات، والديون والأمانات.", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(simple, { v -> env.run { env.repo.putSetting("simple_mode", if (v) "1" else "0") }; tick++ })
            }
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
            if (linked && !hasPassword) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("حسابك داخل بجوجل — كلمة السر بتتغير من حساب جوجل نفسه.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
            }
        } }
        item { SectionTitle("البيانات", Icons.Filled.Storage, Ink.tool) }
        item { GroupCard(Ink.toolBg) {
            SettingsRow("نسخة احتياطية / استيراد", "ملف JSON أو نسخة من السحابة", Icons.Filled.Backup, Ink.tool) { onOpen("backup") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("الملفات الشخصية", "أكتر من ملف بحسابات منفصلة", Icons.Filled.Person, Ink.tool) { onOpen("profiles") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("بنود الدخل والمصروف", "زوّد أو اخفي بند", Icons.Filled.Category, Ink.tool) { onOpen("cats") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("التسويات والسجل", "جرد الحسابات وترجيع أي حركة اتحذفت", Icons.Filled.History, Ink.tool) { showData = true }
        } }
        item { SectionTitle("الشاشة", Icons.Filled.Dashboard, Ink.jam) }
        item { GroupCard(Ink.jamBg) {
            SettingsRow("أقسام الرئيسية", "زوّد أو اخفي قسم من الرئيسية", Icons.Filled.Apps, Ink.jam) { onOpen("sections") }
        } }
        item { SectionTitle("أدوات مالية", Icons.Filled.Apps, Ink.jam) }
        item { GroupCard(Ink.neutralBg) {
            SettingsRow("أدوات مالية", "الفواتير والأهداف والميزانيات والاستثمارات...", Icons.Filled.Apps, Ink.jam) { onOpen("tools") }
        } }
        item { SectionTitle("شارك التطبيق", Icons.Filled.Share, Ink.income) }
        item { GroupCard(Ink.incomeBg) {
            SettingsRow("شارك التطبيق", "ابعت لينك التطبيق لأي حد", Icons.Filled.Share, Ink.income) { shareApp(act) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow("ادعُ صديق", "دعوة منك مع لينك التحميل", Icons.Filled.PersonAdd, Ink.income) { inviteFriend(act) }
        } }
        if (linked) {
            item { SectionTitle("الحساب", Icons.Filled.Person, MaterialTheme.colorScheme.onSurfaceVariant) }
            item { GroupCard(Ink.neutralBg) {
                SettingsRow("فصل الحساب / تسجيل الخروج", "البيانات تفضل محفوظة على الجهاز", Icons.Filled.Logout, MaterialTheme.colorScheme.onSurfaceVariant) { confirmOut = true }
            } }
        }
        if (msg.isNotEmpty()) item { Text(msg, color = MaterialTheme.colorScheme.error) }
    }
    if (confirmOut) AlertDialog(onDismissRequest = { confirmOut = false }, title = { Text("تسجيل الخروج؟") },
        text = { Text("هيتم فصل الحساب والمزامنة هتتوقف. بياناتك على الجهاز مش هتتمسح، وتقدر ترجع تسجّل دخول تاني بنفس الإيميل.") },
        confirmButton = { TextButton({ Cloud.signOut(act); app.unlink(); confirmOut = false; tick++; onSignedOut() }) { Text("خروج") } },
        dismissButton = { TextButton({ confirmOut = false }) { Text("إلغاء") } })
    if (showData) AlertDialog(onDismissRequest = { showData = false }, title = { Text("التسويات والسجل") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ showData = false; onOpen("recon") }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text("جرد الحسابات", style = MaterialTheme.typography.titleMedium) }
            Button({ showData = false; onOpen("audit") }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text("سجل العمليات والمحذوفات", style = MaterialTheme.typography.titleMedium) }
        } },
        confirmButton = { TextButton({ showData = false }) { Text("إغلاق") } })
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

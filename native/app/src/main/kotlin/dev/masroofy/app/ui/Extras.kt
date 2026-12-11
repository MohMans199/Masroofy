package dev.masroofy.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.masroofy.app.BuildConfig

// ============================ مشاركة التطبيق ودعوة صديق ============================

/** رابط التطبيق: صفحة الموقع، ومنها لينك تحميل الأندرويد. */
fun appLink(): String = BuildConfig.UPDATE_URL.removeSuffix("/android-latest.json").trim()

private fun shareText(ctx: Context, title: String, text: String) {
    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    runCatching { ctx.startActivity(Intent.createChooser(i, title)) }
}

/** يشارك التطبيق نفسه: لينك + سطر بيشرحه. */
fun shareApp(ctx: Context) {
    var t = "مصروفي — تطبيق بسيط بيسجّل مصروفك في ثانية ويعرفك فلوسك رايحة فين.\nبيشتغل على الموبايل والموقع بنفس البيانات."
    val link = appLink()
    if (link.isNotEmpty()) t += "\n" + link
    shareText(ctx, "شارك التطبيق", t)
}

/** دعوة صديق: نفس اللينك بجملة دعوة من صاحب التطبيق. */
fun inviteFriend(ctx: Context) {
    var t = "جرّب «مصروفي» معايا — كل مصاريفك في مكان واحد، وتعرف فاضل لك كام أول بأول."
    val link = appLink()
    if (link.isNotEmpty()) t += "\nحمّله من هنا: " + link
    shareText(ctx, "ادعُ صديق", t)
}

// ============================ أقسام الرئيسية ============================

/** قسم من أقسام الرئيسية. الأساسي ظاهر افتراضيًا، والباقي بيتفعّل من المزيد ← أقسام الرئيسية. */
data class HomeSectionDef(val key: String, val title: String, val sub: String, val core: Boolean)

val HOME_SECTIONS = listOf(
    HomeSectionDef("assets", "الأمانات والديون", "الديون والأمانات والجمعيات وحاجات معايا", true),
    HomeSectionDef("insights", "التحليل الذكي", "نصايح وأرقام عن شهرك", true),
    HomeSectionDef("bills", "الفواتير", "فواتير مستنية الدفع", false),
    HomeSectionDef("goals", "الأهداف", "اللي بتجمّع له", false),
    HomeSectionDef("budgets", "الميزانيات", "حد شهري لكل بند", false),
    HomeSectionDef("invs", "الاستثمارات", "أسهم وذهب وودائع", false),
    HomeSectionDef("salary", "الراتب", "راتبك وموعد قبضه", false),
    HomeSectionDef("alerts", "التنبيهات", "المواعيد القريبة والتنبيهات", false),
    HomeSectionDef("zakat", "الزكاة", "حساب الزكاة", false)
)

/** القسم ظاهر في الرئيسية ولا لأ. الأساسي ظاهر إلا لو المستخدم قفله. */
fun sectionOn(settings: Map<String, String>, key: String): Boolean {
    val d = HOME_SECTIONS.firstOrNull { it.key == key } ?: return false
    return (settings["sec_" + key] ?: if (d.core) "1" else "0") == "1"
}

@Composable fun sectionIcon(key: String): ImageVector = when (key) {
    "assets" -> Icons.Filled.Handshake
    "insights" -> Icons.Filled.Lightbulb
    "bills" -> Icons.Filled.Receipt
    "goals" -> Icons.Filled.Flag
    "budgets" -> Icons.Filled.PieChart
    "invs" -> Icons.Filled.TrendingUp
    "salary" -> Icons.Filled.Payments
    "calendar" -> Icons.Filled.CalendarMonth
    "alerts" -> Icons.Filled.Notifications
    "zakat" -> Icons.Filled.VolunteerActivism
    "prices" -> Icons.Filled.Paid
    "assistant" -> Icons.Filled.SmartToy
    else -> Icons.Filled.Apps
}

@Composable fun sectionColor(key: String): Color = when (key) {
    "assets" -> Ink.debt
    "insights" -> Ink.info
    "bills" -> Ink.bill
    "goals" -> Ink.goal
    "budgets" -> Ink.income
    "invs" -> Ink.invest
    "salary" -> Ink.tool
    "calendar" -> Ink.transfer
    "alerts" -> Ink.warn
    "zakat", "prices" -> Ink.zakat
    "assistant" -> Ink.info
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable fun sectionBg(key: String): Color = when (key) {
    "assets" -> Ink.transferBg
    "insights" -> Ink.toolBg
    "bills" -> Ink.billBg
    "goals" -> Ink.goalBg
    "invs" -> Ink.investBg
    "alerts" -> Ink.warnBg
    "zakat" -> Ink.zakatBg
    else -> Ink.neutralBg
}

/** كل الأدوات اللي مش ظاهرة في الرئيسية، في مكان واحد من غير تكرار. */
@Composable fun ToolsHubScreen(env: Env, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val tools = HOME_SECTIONS.filter { !sectionOn(env.settings, it.key) }
    Page("أدوات مالية", onBack) {
        item { Note("اللي بتستخدمه كل يوم حطه في الرئيسية من الإعدادات ← أقسام الرئيسية، والباقي بيفضل هنا.") }
        if (tools.isEmpty()) item { Note("كل الأدوات ظاهرة في الرئيسية.") }
        items(tools.chunked(3).toList()) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t -> QuickTile(t.title, sectionIcon(t.key), sectionColor(t.key), { onOpen(t.key) }, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** الإعدادات ← أقسام الرئيسية: يفعّل أو يقفل أي قسم. المقفول بيفضل موجود في المزيد. */
@Composable fun SectionsScreen(env: Env, onBack: () -> Unit) {
    Page("أقسام الرئيسية", onBack) {
        item { Note("اللي بتفعّله بيظهر في الرئيسية. اللي بتقفله مش بيتشال من التطبيق — بتلاقيه في المزيد.") }
        item { GroupCard(Ink.neutralBg) {
            HOME_SECTIONS.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(sectionIcon(s.key), null, tint = sectionColor(s.key), modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium)
                        Text(s.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(sectionOn(env.settings, s.key), { v ->
                        env.run { env.repo.putSetting("sec_" + s.key, if (v) "1" else "0") }
                    })
                }
            }
        } }
    }
}

package dev.masroofy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.masroofy.core.Insights

/**
 * عناصر بتبني التسلسل البصري: كل مجموعة ليها عنوان بشريط لون وأيقونة،
 * وكروت بخلفيات مختلفة المعنى، فالعين بتفصل الأقسام بدل ما تشوف بلوك واحد.
 */

/** عنوان قسم: شريط لون + أيقونة + نص + زر اختياري على الشمال. */
@Composable fun SectionTitle(text: String, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.primary, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(width = 5.dp, height = 22.dp).clip(RoundedCornerShape(3.dp)).background(color))
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = color, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** كارت مجموعة بخلفية معناها ثابت (دخل/مصروف/تحويل/محايد). */
@Composable fun GroupCard(bg: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/** رقم صغير بعنوان — بيستخدم في صفوف الإحصائيات. */
@Composable fun MiniStat(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

/** سطر تحليل: نقطة ملوّنة + النص. level: bad/warn/غير كده. */
@Composable fun InsightRow(n: Insights.Note) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 7.dp).size(9.dp).clip(RoundedCornerShape(50)).background(Ink.levelColor(n.level)))
        Text(n.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** كارت "تحليل ذكي": أول كام ملاحظة، وزرار للمزيد. */
@Composable fun InsightCard(notes: List<Insights.Note>, max: Int = 4, onMore: (() -> Unit)? = null) {
    val shown = notes.take(max)
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (shown.isEmpty()) Text("سجّل كام حركة وهتظهر هنا تحليلات وتنبيهات عن فلوسك.", style = MaterialTheme.typography.bodyMedium)
            shown.forEachIndexed { i, n -> if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); InsightRow(n) }
            if (onMore != null && notes.size > max) {
                TextButton(onMore, Modifier.fillMaxWidth()) { Text("شوف التحليل كله (${notes.size})") }
            }
        }
    }
}

/** بلاطة اختصار بأيقونة ولون — للشبكة في الرئيسية. */
@Composable fun QuickTile(title: String, icon: ImageVector, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(onClick = onClick, modifier = modifier.heightIn(min = 84.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
        }
    }
}

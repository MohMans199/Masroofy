package dev.masroofy.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

private val Green = Color(0xFF0B7A5E)
private val GreenDark = Color(0xFF57D9A8)
private val Amber = Color(0xFFB8860B)
private val AmberDark = Color(0xFFE8B84A)

/**
 * ألوان دلالية ثابتة المعنى في كل الشاشات: أخضر للدخل، أحمر للمصروف، أزرق للتحويل،
 * برتقالي للتحذير. الخلفيات فاتحة جدًا (أو غامقة في الوضع الليلي) عشان الكروت تبان
 * كمجموعات منفصلة بدل ما كل حاجة تبقى نفس اللون.
 */
object Ink {
    val income: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF63E2A8) else Color(0xFF0F7B4A)
    val expense: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFA79B) else Color(0xFFB3261E)
    val transfer: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFA8CBFF) else Color(0xFF1A5FA8)
    val warn: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFD37A) else Color(0xFF9A6B00)
    val info: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7FD7C0) else Color(0xFF0B6E5B)
    val incomeBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF10382A) else Color(0xFFE4F6EC)
    val expenseBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3C1A16) else Color(0xFFFCEAE8)
    val transferBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF12293F) else Color(0xFFE7F0FB)
    val warnBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3A2E10) else Color(0xFFFFF5DE)
    val neutralBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF172420) else Color(0xFFF0F4F2)
    // ألوان إضافية: كل نوع من الأدوات له لون ثابت عشان العين تفصل الحاجات عن بعضها بسرعة.
    val debt: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFB4A2) else Color(0xFF9C3B1B)
    val debtBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3A1E15) else Color(0xFFFDEDE6)
    val trust: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7FE0D0) else Color(0xFF0B6B5F)
    val trustBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF0F2F2B) else Color(0xFFE3F6F2)
    val jam: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFC9B6FF) else Color(0xFF5B3DBD)
    val jamBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF241C3D) else Color(0xFFEFE9FC)
    val goal: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF9BE59B) else Color(0xFF1F7A33)
    val goalBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF15301A) else Color(0xFFE6F6E8)
    val invest: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF9FB8FF) else Color(0xFF2A3F9E)
    val investBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1B2340) else Color(0xFFE8ECFB)
    val bill: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFC98A) else Color(0xFF8A4B00)
    val billBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF35240D) else Color(0xFFFDF0DF)
    val zakat: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFE8C77A) else Color(0xFF6B4E00)
    val zakatBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E2612) else Color(0xFFFAF3DF)
    val tool: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFA9C7D8) else Color(0xFF26566B)
    val toolBg: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF17272E) else Color(0xFFE9F2F6)
    /** لون نقطة التحليل حسب خطورته. */
    @Composable fun levelColor(level: String): Color = when (level) {
        "bad" -> expense; "warn" -> warn; else -> info
    }
}

private val Light = lightColorScheme(
    primary = Green, onPrimary = Color.White, primaryContainer = Color(0xFFD2F0E4), onPrimaryContainer = Color(0xFF00352A),
    secondary = Color(0xFF1A5FA8), onSecondary = Color.White, secondaryContainer = Color(0xFFDDE9FA), onSecondaryContainer = Color(0xFF0A2C52),
    tertiary = Amber, onTertiary = Color.White, tertiaryContainer = Color(0xFFFFF0CC), onTertiaryContainer = Color(0xFF3A2A00),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFFCEAE8), onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF6F8F7), onBackground = Color(0xFF111917),
    surface = Color.White, onSurface = Color(0xFF111917),
    surfaceVariant = Color(0xFFE7EDEA), onSurfaceVariant = Color(0xFF414944),
    outline = Color(0xFFB6C0BA), outlineVariant = Color(0xFFD9E1DD)
)

private val Dark = darkColorScheme(
    primary = GreenDark, onPrimary = Color(0xFF00382A), primaryContainer = Color(0xFF0C3B2E), onPrimaryContainer = Color(0xFFB8F0DC),
    secondary = Color(0xFF9CC7FF), onSecondary = Color(0xFF002B52), secondaryContainer = Color(0xFF15304A), onSecondaryContainer = Color(0xFFD3E4FF),
    tertiary = AmberDark, onTertiary = Color(0xFF3A2A00), tertiaryContainer = Color(0xFF3A2E10), onTertiaryContainer = Color(0xFFFFE9B0),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF3C1A16), onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF0B1210), onBackground = Color(0xFFE2E9E5),
    surface = Color(0xFF131C18), onSurface = Color(0xFFE2E9E5),
    surfaceVariant = Color(0xFF1D2A24), onSurfaceVariant = Color(0xFFBFC9C3),
    outline = Color(0xFF5A6B63), outlineVariant = Color(0xFF2A3A33)
)

/** خطوط أكبر شوية من الافتراضي (طلب المستخدم): قراءة أسهل وأهداف لمس أكبر. */
private val Big = Typography(
    headlineLarge = TextStyle(fontSize = 38.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 18.sp), bodyMedium = TextStyle(fontSize = 16.sp), bodySmall = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium), labelMedium = TextStyle(fontSize = 14.sp), labelSmall = TextStyle(fontSize = 12.sp))

private val Rounded = Shapes(
    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp))

@Composable fun MasroofyTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Big, shapes = Rounded, content = content)

/** أرقام إنجليزية دايمًا (Locale.US) في كل الأرصدة والتواريخ. */
fun fmt(n: Double): String = if (abs(n - Math.round(n)) < 0.005) String.format(Locale.US, "%,d", Math.round(n)) else String.format(Locale.US, "%,.2f", n)
fun nowIso(): String = java.time.LocalDateTime.now().withSecond(0).withNano(0).toString()

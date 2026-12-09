package dev.masroofy.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

private val Green = Color(0xFF0E7A57)
private val Light = lightColorScheme(primary = Green, onPrimary = Color.White, primaryContainer = Color(0xFFD3F2E4), secondary = Color(0xFFB8860B), background = Color(0xFFF6F8F7), surface = Color.White)
private val Dark = darkColorScheme(primary = Color(0xFF52D6A2), onPrimary = Color(0xFF00382A), primaryContainer = Color(0xFF0E3B2E), secondary = Color(0xFFE8B84A), background = Color(0xFF0C1411), surface = Color(0xFF14201B))

/** خطوط أكبر شوية من الافتراضي (طلب المستخدم): قراءة أسهل وأهداف لمس أكبر. */
private val Big = Typography(
    headlineLarge = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Bold), headlineMedium = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), titleMedium = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 18.sp), bodyMedium = TextStyle(fontSize = 16.sp), bodySmall = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium), labelMedium = TextStyle(fontSize = 14.sp), labelSmall = TextStyle(fontSize = 12.sp))

@Composable fun MasroofyTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Big, content = content)

/** أرقام إنجليزية دايمًا (Locale.US) في كل الأرصدة والتواريخ. */
fun fmt(n: Double): String = if (abs(n - Math.round(n)) < 0.005) String.format(Locale.US, "%,d", Math.round(n)) else String.format(Locale.US, "%,.2f", n)
fun nowIso(): String = java.time.LocalDateTime.now().withSecond(0).withNano(0).toString()

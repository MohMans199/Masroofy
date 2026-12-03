package dev.masroofy.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.masroofy.app.MasroofyApp
import dev.masroofy.app.security.Biometric
import dev.masroofy.app.security.PinStore

private enum class Gate { SETUP, LOCK, MAIN }

/**
 * بوابة الدخول. مفيش أي انتظار للإنترنت هنا: لو في ملف محلي + رقم سري → شاشة القفل مباشرة (بصمة/PIN) → الرئيسية من Room.
 * تسجيل الدخول السحابي (Firebase) خطوة اختيارية للمزامنة ومش جزء من فتح التطبيق.
 */
@Composable fun AppRoot(act: FragmentActivity, app: MasroofyApp) {
    var gate by remember { mutableStateOf(if (app.profileId == null || !app.pins.hasPin) Gate.SETUP else Gate.LOCK) }
    MasroofyTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize()) {
                when (gate) {
                    Gate.SETUP -> SetupScreen(act, app) { gate = Gate.MAIN }
                    Gate.LOCK -> LockScreen(act, app.pins) { gate = Gate.MAIN }
                    Gate.MAIN -> MainScreen(act, app)
                }
            }
        }
    }
}

@Composable private fun SetupScreen(act: FragmentActivity, app: MasroofyApp, done: () -> Unit) {
    var pin by remember { mutableStateOf("") }; var pin2 by remember { mutableStateOf("") }; var bio by remember { mutableStateOf(false) }
    val ok = pin.length in 4..8 && pin == pin2
    Column(Modifier.fillMaxSize().padding(24.dp).systemBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Text("أهلًا بك في مصروفي", style = MaterialTheme.typography.headlineMedium)
        Text("بياناتك بتتحفظ على جهازك وبتفتح بدون إنترنت. الرقم السري بيحمي فتح التطبيق، والبصمة اختيارية.", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("رقم سري (4 إلى 8 أرقام)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(8) }, label = { Text("تأكيد الرقم السري") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(),
            isError = pin2.isNotEmpty() && pin != pin2)
        if (Biometric.available(act)) Row(verticalAlignment = Alignment.CenterVertically) { Switch(bio, { bio = it }); Spacer(Modifier.width(8.dp)); Text("افتح بالبصمة / الوجه") }
        else Text("البصمة غير متاحة: سجّل بصمة في إعدادات الهاتف، وبعدين فعّلها من المزيد.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = {
            if (app.profileId == null) app.createProfile()
            app.pins.setPin(pin); app.pins.biometricEnabled = bio; done()
        }, enabled = ok, modifier = Modifier.fillMaxWidth()) { Text("ابدأ") }
        Text("تسجيل الدخول بجوجل للمزامنة السحابية: يتفعّل في مرحلة المزامنة، وهو اختياري.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable private fun LockScreen(act: FragmentActivity, pins: PinStore, unlocked: () -> Unit) {
    var pin by remember { mutableStateOf("") }; var msg by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (pins.biometricEnabled && Biometric.available(act)) Biometric.prompt(act, "افتح مصروفي", unlocked) }
    fun tryPin() {
        when (val r = pins.verify(pin)) {
            PinStore.Result.Ok -> unlocked()
            is PinStore.Result.Wrong -> { msg = "الرقم غلط. باقي ${r.left} محاولات قبل التأخير."; pin = "" }
            is PinStore.Result.Locked -> { msg = "محاولات كتير. استنى ${r.ms / 1000} ثانية."; pin = "" }
        }
    }
    Column(Modifier.fillMaxSize().padding(24.dp).systemBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("مصروفي", style = MaterialTheme.typography.headlineLarge)
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("الرقم السري") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
        Button(onClick = ::tryPin, enabled = pin.length >= 4) { Text("فتح") }
        if (pins.biometricEnabled && Biometric.available(act)) TextButton(onClick = { Biometric.prompt(act, "افتح مصروفي", unlocked) }) { Text("البصمة") }
    }
}

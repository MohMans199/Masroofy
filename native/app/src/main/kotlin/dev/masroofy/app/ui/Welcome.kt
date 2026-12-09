package dev.masroofy.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.google.firebase.auth.FirebaseUser
import dev.masroofy.app.MasroofyApp
import dev.masroofy.app.cloud.Cloud
import dev.masroofy.app.sync.SyncScheduler
import kotlinx.coroutines.launch

private enum class WMode { HOME, SIGNIN, SIGNUP, VERIFY, RESET }

/** قواعد كلمة السر: 8 حروف على الأقل وفيها حرف ورقم. */
fun passwordProblem(p: String): String? = when {
    p.length < 8 -> "كلمة السر لازم تكون 8 خانات على الأقل."
    p.none { it.isLetter() } -> "كلمة السر لازم فيها حرف واحد على الأقل."
    p.none { it.isDigit() } -> "كلمة السر لازم فيها رقم واحد على الأقل."
    else -> null
}
fun emailOk(e: String) = android.util.Patterns.EMAIL_ADDRESS.matcher(e.trim()).matches()

/**
 * شاشة الترحيب (أول تشغيل): جوجل / إنشاء حساب بالإيميل (مع تفعيل) / دخول / نسيت كلمة السر / متابعة كضيف على الجهاز.
 * بعد نجاح الدخول بنربط الملف المحلي بـ UID الحساب ونبدأ المزامنة (الدمج مش الاستبدال). الضيف بيشتغل محليًا ويقدر يربط حساب بعدين من الرئيسية.
 */
@Composable fun WelcomeScreen(act: FragmentActivity, app: MasroofyApp, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(WMode.HOME) }; var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var msg by remember { mutableStateOf("") }; var info by remember { mutableStateOf("") }
    val available = remember { Cloud.available(act) }

    fun finish(u: FirebaseUser) { if (app.profileId == null) app.createProfile(); app.linkOwner(u.uid); app.reg.syncEnabled = true; SyncScheduler.kick(act, 0); done() }
    fun go(block: suspend () -> Unit) { scope.launch { busy = true; msg = ""; info = ""; try { block() } catch (e: Exception) { msg = Cloud.friendly(e) } finally { busy = false } } }

    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Text("مصروفي", style = MaterialTheme.typography.headlineLarge)
        if (!available && mode != WMode.HOME) Text("تسجيل الدخول غير مفعّل في البناء ده (ملف google-services.json ناقص). راجع SETUP.md، أو كمّل كضيف.", color = MaterialTheme.colorScheme.error)
        when (mode) {
            WMode.HOME -> {
                Text("حساب واحد لبياناتك على الموبايل والموقع، ومحفوظة ومتزامنة. التطبيق بيشتغل بدون إنترنت، والنت للمزامنة والنسخ الاحتياطي بس.", style = MaterialTheme.typography.bodyLarge)
                Big("الدخول / التسجيل بحساب جوجل", { go { Cloud.signInGoogle(act).fold({ finish(it) }, { msg = Cloud.friendly(it) }) } }, enabled = !busy && available)
                Big("إنشاء حساب بالإيميل", { mode = WMode.SIGNUP; msg = "" }, tonal = true, enabled = !busy)
                Big("عندي حساب (دخول بالإيميل)", { mode = WMode.SIGNIN; msg = "" }, tonal = true, enabled = !busy)
                TextButton({ if (app.profileId == null) app.createProfile(); done() }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("كمّل كضيف (على الجهاز ده بس)") }
                Note("الضيف: بياناتك على الجهاز ومش بتتحفظ في السحابة ولا بتظهر في الموقع لحد ما تربط حساب (من الرئيسية). لو مسحت التطبيق قبلها هتضيع.")
            }
            WMode.SIGNIN, WMode.SIGNUP -> {
                val up = mode == WMode.SIGNUP
                Text(if (up) "إنشاء حساب جديد" else "تسجيل الدخول", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(email, { email = it.trim() }, label = { Text("الإيميل") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pass, { pass = it }, label = { Text("كلمة السر") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                if (up) { OutlinedTextField(pass2, { pass2 = it }, label = { Text("تأكيد كلمة السر") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(), isError = pass2.isNotEmpty() && pass != pass2)
                    Note("كلمة السر: 8 خانات على الأقل وفيها حرف ورقم. هنبعتلك إيميل تفعيل.") }
                if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
                Big(if (up) "إنشاء الحساب" else "دخول", {
                    val pr = if (up) passwordProblem(pass) else null
                    when {
                        !emailOk(email) -> msg = "اكتب إيميل صحيح."
                        up && pr != null -> msg = pr
                        up && pass != pass2 -> msg = "كلمتا السر مش متطابقتين."
                        !up && pass.isEmpty() -> msg = "اكتب كلمة السر."
                        else -> go {
                            Cloud.signInEmail(act, email.trim(), pass, up).fold({ u ->
                                if (up) { Cloud.sendVerification(act).onFailure { info = "اتعمل الحساب لكن تعذر إرسال إيميل التفعيل: " + Cloud.friendly(it) }; mode = WMode.VERIFY }
                                else if (u.isEmailVerified) finish(u)
                                else { mode = WMode.VERIFY; info = "الإيميل ده لسه ما اتفعّلش. فعّله من الرسالة اللي وصلتك." }
                            }, { msg = Cloud.friendly(it) })
                        }
                    }
                }, enabled = !busy && available)
                if (!up) TextButton({ mode = WMode.RESET; msg = "" }) { Text("نسيت كلمة السر؟") }
                TextButton({ mode = WMode.HOME; msg = "" }) { Text("رجوع") }
            }
            WMode.VERIFY -> {
                Text("فعّل الإيميل", style = MaterialTheme.typography.titleLarge)
                Text("بعتنا رسالة تفعيل على $email. افتحها واضغط على الرابط، وبعدين ارجع هنا واضغط \"فعّلت\". شوف الـSpam لو ما وصلتش.")
                if (info.isNotEmpty()) Note(info); if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
                Big("فعّلت الإيميل", { go { Cloud.isVerified(act).fold({ ok -> if (ok) Cloud.user(act)?.let { finish(it) } else msg = "لسه ما اتفعّلش. اضغط على الرابط في الرسالة وجرّب تاني." }, { msg = Cloud.friendly(it) }) } }, enabled = !busy)
                Big("ابعت الرسالة تاني", { go { Cloud.sendVerification(act).fold({ info = "اتبعتت رسالة جديدة." }, { msg = Cloud.friendly(it) }) } }, tonal = true, enabled = !busy)
                TextButton({ Cloud.signOut(act); mode = WMode.HOME; pass = ""; pass2 = ""; msg = ""; info = "" }) { Text("رجوع") }
            }
            WMode.RESET -> {
                Text("استعادة كلمة السر", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(email, { email = it.trim() }, label = { Text("الإيميل") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                if (info.isNotEmpty()) Text(info); if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
                Big("ابعت رابط الاستعادة", { if (!emailOk(email)) msg = "اكتب إيميل صحيح." else go { Cloud.resetPassword(act, email).fold({ info = "لو الإيميل ده مسجّل هيوصله رابط لتغيير كلمة السر." }, { msg = Cloud.friendly(it) }) } }, enabled = !busy && available)
                TextButton({ mode = WMode.SIGNIN; msg = ""; info = "" }) { Text("رجوع") }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

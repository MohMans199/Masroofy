package dev.masroofy.app.security

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.hardware.fingerprint.FingerprintManagerCompat
import androidx.core.os.CancellationSignal
import androidx.fragment.app.FragmentActivity

/**
 * فتح بالبصمة: بصمة الإصبع فقط، بدون بصمة الوجه.
 * بنستخدم FingerprintManager (متوفر من أندرويد 6) بدل BiometricPrompt،
 * لأن BiometricPrompt بيسمح للنظام يعرض بصمة الوجه كمان على الأجهزة اللي بتعتبرها "قوية".
 * شغال محليًا بالكامل ومش بيحتاج إنترنت.
 */
object Biometric {
    private fun fm(ctx: Context) = FingerprintManagerCompat.from(ctx)

    /** متاح؟ لازم يكون فيه مستشعر بصمة وجوّه بصمة مسجّلة في إعدادات الهاتف. */
    fun available(a: FragmentActivity): Boolean = runCatching {
        val m = fm(a); m.isHardwareDetected && m.hasEnrolledFingerprints
    }.getOrDefault(false)

    fun prompt(a: FragmentActivity, title: String, onOk: () -> Unit, onFail: () -> Unit = {}) {
        if (!available(a)) { onFail(); return }
        var done = false
        val cb = object : FingerprintManagerCompat.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: FingerprintManagerCompat.AuthenticationResult?) { if (!done) { done = true; onOk() } }
            override fun onAuthenticationError(errMsgId: Int, errString: CharSequence?) { if (!done) { done = true; onFail() } }
        }
        runCatching { fm(a).authenticate(null, 0, CancellationSignal(), cb, Handler(Looper.getMainLooper())) }.onFailure { onFail() }
    }
}

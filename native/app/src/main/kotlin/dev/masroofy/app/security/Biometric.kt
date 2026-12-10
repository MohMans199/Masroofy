package dev.masroofy.app.security

import android.content.Context
import android.hardware.fingerprint.FingerprintManager
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.fragment.app.FragmentActivity

/**
 * فتح بالبصمة: بصمة الإصبع فقط، بدون بصمة الوجه.
 *
 * بنستخدم FingerprintManager (أندرويد 6+) مش BiometricPrompt، لأن BiometricPrompt
 * بيسمح للنظام يعرض بصمة الوجه على الأجهزة اللي بتعتبرها "قوية".
 * شغال محليًا بالكامل ومش بيحتاج إنترنت.
 */
@Suppress("DEPRECATION")
object Biometric {

    private fun fm(ctx: Context): FingerprintManager? =
        ctx.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager

    /** متاح؟ لازم يكون فيه مستشعر بصمة إصبع، وجوّه بصمة مسجّلة في إعدادات الهاتف. */
    fun available(a: FragmentActivity): Boolean = runCatching {
        val m = fm(a)
        m != null && m.isHardwareDetected && m.hasEnrolledFingerprints()
    }.getOrDefault(false)

    fun prompt(a: FragmentActivity, title: String, onOk: () -> Unit, onFail: () -> Unit = {}) {
        val m = fm(a)
        if (m == null || !available(a)) { onFail(); return }
        var done = false
        val cb = object : FingerprintManager.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: FingerprintManager.AuthenticationResult?) {
                if (!done) { done = true; onOk() }
            }
            override fun onAuthenticationError(errMsgId: Int, errString: CharSequence?) {
                if (!done) { done = true; onFail() }
            }
        }
        runCatching {
            m.authenticate(null, CancellationSignal(), 0, cb, Handler(Looper.getMainLooper()))
        }.onFailure { onFail() }
    }
}

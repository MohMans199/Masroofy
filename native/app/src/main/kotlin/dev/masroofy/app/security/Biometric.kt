package dev.masroofy.app.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** BiometricPrompt يشتغل محليًا بالكامل ومش بيحتاج إنترنت. */
object Biometric {
    fun available(a: FragmentActivity) = BiometricManager.from(a).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(a: FragmentActivity, title: String, onOk: () -> Unit, onFail: () -> Unit = {}) {
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(code: Int, msg: CharSequence) = onFail()
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setNegativeButtonText("استخدم الرقم السري").setAllowedAuthenticators(BIOMETRIC_WEAK).build())
    }
}

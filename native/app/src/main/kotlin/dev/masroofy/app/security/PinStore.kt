package dev.masroofy.app.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * الرقم السري: PBKDF2-HMAC-SHA256 بملح عشوائي و120 ألف دورة، محفوظ داخل EncryptedSharedPreferences
 * (المفتاح الرئيسي داخل Android Keystore). مفيش الرقم نفسه ولا كلمة مرور أي حساب بتتخزن.
 * محاولات خاطئة متكررة = تأخير متصاعد (يتحسب من ساعة الجهاز المحلية، مش من الإنترنت).
 */
class PinStore(ctx: Context) {
    private val sp: SharedPreferences = EncryptedSharedPreferences.create(
        ctx, "masroofy_secure",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    val hasPin get() = sp.contains("hash")
    var biometricEnabled: Boolean
        get() = sp.getBoolean("bio", false)
        set(v) { sp.edit().putBoolean("bio", v).apply() }

    fun setPin(pin: String) {
        require(pin.length in 4..8 && pin.all { it.isDigit() })
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp.edit().putString("salt", b64(salt)).putString("hash", b64(derive(pin, salt))).putInt("fails", 0).putLong("until", 0).apply()
    }

    sealed interface Result { data object Ok : Result; data class Wrong(val left: Int) : Result; data class Locked(val ms: Long) : Result }

    fun verify(pin: String, now: Long = System.currentTimeMillis()): Result {
        val until = sp.getLong("until", 0)
        if (now < until) return Result.Locked(until - now)
        val salt = Base64.decode(sp.getString("salt", "") ?: "", Base64.NO_WRAP)
        val want = Base64.decode(sp.getString("hash", "") ?: "", Base64.NO_WRAP)
        if (want.isNotEmpty() && MessageDigest.isEqual(want, derive(pin, salt))) {
            sp.edit().putInt("fails", 0).putLong("until", 0).apply(); return Result.Ok
        }
        val f = sp.getInt("fails", 0) + 1
        val delay = if (f >= 5) minOf(30_000L shl (f - 5).coerceAtMost(6), 30 * 60_000L) else 0L
        sp.edit().putInt("fails", f).putLong("until", if (delay > 0) now + delay else 0).apply()
        return if (delay > 0) Result.Locked(delay) else Result.Wrong(5 - f)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}

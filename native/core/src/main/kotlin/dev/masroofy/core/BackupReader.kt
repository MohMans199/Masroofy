package dev.masroofy.core

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * يفتح النسخ الاحتياطية السحابية المشفّرة بتاعة الموقع (users/{uid}/backups): تجميع الأجزاء ← مطابقة الطول والبصمة SHA-256 ←
 * فك AES-GCM (مفتاح PBKDF2-SHA256، 250 ألف دورة) ← قراءة JSON. أي تلف أو كلمة سر غلط بيتكشف قبل أي استيراد.
 */
object BackupReader {
    class BackupException(msg: String) : Exception(msg)
    data class Snapshot(val at: String, val profiles: List<Pair<String, String>>, val data: Map<String, CloudMapper.Imported>)

    fun sha256Hex(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun open(meta: Map<String, Any?>, chunks: List<String>, password: String): Snapshot = parse(decryptJson(meta, chunks, password))

    /** يفك التشفير ويرجّع نص JSON الخام (للاستيراد الكامل عن طريق Snapshots.fromBackupJson). */
    fun decryptJson(meta: Map<String, Any?>, chunks: List<String>, password: String): String {
        val data = chunks.joinToString("")
        if ((meta["csize"] as? Number)?.toInt() != data.length) throw BackupException("النسخة ناقصة أو تالفة (الطول مش مطابق)")
        if (meta["sum"] != sha256Hex(data)) throw BackupException("البصمة مش مطابقة: النسخة السحابية تالفة")
        val json = try {
            val salt = Base64.getDecoder().decode(meta["salt"] as String); val iv = Base64.getDecoder().decode(meta["iv"] as String)
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, 250_000, 256)).encoded
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            String(c.doFinal(Base64.getDecoder().decode(data)), Charsets.UTF_8)
        } catch (e: AEADBadTagException) { throw BackupException("كلمة سر النسخ غلط") }
        return json
    }

    @Suppress("UNCHECKED_CAST")
    fun parse(json: String): Snapshot {
        val root = MiniJson.parse(json) as? Map<String, Any?> ?: throw BackupException("ملف النسخة مش بالصيغة المتوقعة")
        if (root["app"] != "masroofy") throw BackupException("ده مش ملف نسخة مصروفي")
        val profs = (root["profiles"] as? List<Map<String, Any?>> ?: emptyList()).map { it["id"].toString() to it["name"].toString() }
        val d = root["data"] as? Map<String, Map<String, Any?>> ?: emptyMap()
        return Snapshot(root["at"]?.toString() ?: "", profs, d.mapValues { CloudMapper.fromProfileData(it.value) })
    }
}

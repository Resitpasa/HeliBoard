package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Minimal secure storage for API secrets using AndroidKeyStore (AES/GCM).
 * Falls back to plain prefs value on very old/broken devices.
 */
object SecureKeyStore {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "heliboard_ai_master_key"
    private const val PREF_VALUE_PREFIX = "enc_"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun putSecret(context: Context, alias: String, value: String) {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        val encrypted = encrypt(value)
        prefs.edit().putString("secure_$alias", encrypted).apply()
    }

    fun getSecret(context: Context, alias: String): String {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        val stored = prefs.getString("secure_$alias", null) ?: return ""
        return runCatching { decrypt(stored) }.getOrElse {
            if (!stored.startsWith(PREF_VALUE_PREFIX)) stored else ""
        }
    }

    fun clearSecret(context: Context, alias: String) {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        prefs.edit().remove("secure_$alias").apply()
    }

    fun setApiKey(context: Context, value: String) = putSecret(context, "ai_api_key", value)
    fun getApiKey(context: Context): String = getSecret(context, "ai_api_key")
    fun clearApiKey(context: Context) = clearSecret(context, "ai_api_key")

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val key = getOrCreateKey() ?: return plain // fallback (should be rare)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val payload = ByteArray(1 + iv.size + enc.size)
        payload[0] = iv.size.toByte()
        System.arraycopy(iv, 0, payload, 1, iv.size)
        System.arraycopy(enc, 0, payload, 1 + iv.size, enc.size)
        return PREF_VALUE_PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (!stored.startsWith(PREF_VALUE_PREFIX)) return stored
        val key = getOrCreateKey() ?: return ""
        val bytes = Base64.decode(stored.removePrefix(PREF_VALUE_PREFIX), Base64.NO_WRAP)
        val ivSize = bytes[0].toInt() and 0xFF
        val iv = bytes.copyOfRange(1, 1 + ivSize)
        val enc = bytes.copyOfRange(1 + ivSize, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(enc), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return@runCatching null
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return@runCatching it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        generator.generateKey()
    }.getOrNull()
}

package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.os.Build
import android.security.KeyPairGeneratorSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.util.Calendar
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.security.auth.x500.X500Principal

/**
 * Secure storage for API secrets using AndroidKeyStore.
 *
 * AES/GCM is used on API 23+, RSA/ECB/PKCS1Padding on API 21-22. The key never leaves the
 * AndroidKeyStore and ciphertext is versioned. Values that are not encrypted by this class are
 * rejected instead of being returned as plaintext.
 */
object SecureKeyStore {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val AES_KEY_ALIAS = "heliboard_ai_master_key_aes"
    private const val RSA_KEY_ALIAS = "heliboard_ai_master_key_rsa"
    private const val PREF_VALUE_PREFIX = "enc_v2_"
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val RSA_TRANSFORMATION = "RSA/ECB/PKCS1Padding"

    fun putSecret(context: Context, alias: String, value: String) {
        val encrypted = encrypt(context, value)
        prefs(context).edit().putString(prefKey(alias), encrypted).apply()
    }

    fun getSecret(context: Context, alias: String): String {
        val stored = prefs(context).getString(prefKey(alias), null) ?: return ""
        if (stored.isEmpty()) return ""
        return runCatching { decrypt(context, stored) }.getOrDefault("")
    }

    fun clearSecret(context: Context, alias: String) {
        prefs(context).edit().remove(prefKey(alias)).apply()
    }

    fun setApiKey(context: Context, value: String) = putSecret(context, "ai_api_key", value)
    fun getApiKey(context: Context): String = getSecret(context, "ai_api_key")
    fun clearApiKey(context: Context) = clearSecret(context, "ai_api_key")

    private fun prefs(context: Context) = DeviceProtectedUtils.getSharedPreferences(context)
    private fun prefKey(alias: String) = "secure_$alias"

    private fun encrypt(context: Context, plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher: Cipher
        val iv: ByteArray?
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val key = getOrCreateAesKey() ?: return ""
            cipher = Cipher.getInstance(AES_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            iv = cipher.iv
        } else {
            val keyPair = getOrCreateRsaKey(context) ?: return ""
            cipher = Cipher.getInstance(RSA_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, keyPair.public)
            iv = null
        }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val payload = if (iv != null) {
            ByteArray(2 + iv.size + encrypted.size).also {
                it[0] = 'A'.code.toByte()
                it[1] = iv.size.toByte()
                System.arraycopy(iv, 0, it, 2, iv.size)
                System.arraycopy(encrypted, 0, it, 2 + iv.size, encrypted.size)
            }
        } else {
            ByteArray(1 + encrypted.size).also {
                it[0] = 'R'.code.toByte()
                System.arraycopy(encrypted, 0, it, 1, encrypted.size)
            }
        }
        return PREF_VALUE_PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(context: Context, stored: String): String {
        // Never fall back to plaintext: a legacy/unencrypted value is discarded.
        if (!stored.startsWith(PREF_VALUE_PREFIX)) return ""
        val bytes = Base64.decode(stored.removePrefix(PREF_VALUE_PREFIX), Base64.NO_WRAP)
        if (bytes.isEmpty()) return ""
        return when (bytes[0].toInt().toChar()) {
            'A' -> {
                if (bytes.size < 2) return ""
                val key = getOrCreateAesKey() ?: return ""
                val ivSize = bytes[1].toInt() and 0xFF
                if (ivSize <= 0 || bytes.size < 2 + ivSize) return ""
                val cipher = Cipher.getInstance(AES_TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(2, 2 + ivSize)))
                String(cipher.doFinal(bytes.copyOfRange(2 + ivSize, bytes.size)), Charsets.UTF_8)
            }
            'R' -> {
                val keyPair = getOrCreateRsaKey(context) ?: return ""
                val cipher = Cipher.getInstance(RSA_TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, keyPair.private)
                String(cipher.doFinal(bytes.copyOfRange(1, bytes.size)), Charsets.UTF_8)
            }
            else -> ""
        }
    }

    private fun getOrCreateAesKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(AES_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return@runCatching it }
        val spec = KeyGenParameterSpec.Builder(
            AES_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply { init(spec) }.generateKey()
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun getOrCreateRsaKey(context: Context): KeyPair? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(RSA_KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
        if (existing != null) return@runCatching KeyPair(existing.certificate.publicKey, existing.privateKey)
        val end = Calendar.getInstance().apply { add(Calendar.YEAR, 50) }.time
        val spec = KeyPairGeneratorSpec.Builder(context)
            .setAlias(RSA_KEY_ALIAS)
            .setSubject(X500Principal("CN=HeliBoard AI"))
            .setSerialNumber(BigInteger.ONE)
            .setStartDate(Date())
            .setEndDate(end)
            .build()
        KeyPairGenerator.getInstance("RSA", ANDROID_KEYSTORE).apply { initialize(spec) }.generateKeyPair()
    }.getOrNull()
}

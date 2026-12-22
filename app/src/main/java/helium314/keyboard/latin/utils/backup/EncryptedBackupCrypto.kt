// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.backup

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

sealed class BackupCryptoException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidFormatException(message: String, cause: Throwable? = null) : BackupCryptoException(message, cause)
    class UnsupportedVersionException(val foundVersion: Int, val supportedVersion: Int) :
        BackupCryptoException("Unsupported backup format version: $foundVersion (supported: $supportedVersion)")
    class WrongPasswordOrCorruptedException(message: String, cause: Throwable? = null) :
        BackupCryptoException(message, cause)
}

enum class PasswordStrength { WEAK, MEDIUM, STRONG }

/**
 * Versioned encrypted container for `.obbackup` files.
 *
 * Binary layout:
 * - 8 bytes magic: "OBBACKUP"
 * - 4 bytes big-endian format version (currently 1)
 * - 4 bytes big-endian PBKDF2 iteration count
 * - 1 byte salt length + salt bytes
 * - 1 byte IV length + IV bytes
 * - 4 bytes big-endian ciphertext length + AES-GCM ciphertext (with 128-bit auth tag)
 *
 * All header bytes before ciphertext are authenticated as GCM AAD.
 */
object EncryptedBackupCrypto {
    val MAGIC = "OBBACKUP".toByteArray(Charsets.US_ASCII)
    const val FORMAT_VERSION = 1
    const val DEFAULT_PBKDF2_ITERATIONS = 120_000
    const val MIN_PBKDF2_ITERATIONS = 10_000
    const val MAX_PBKDF2_ITERATIONS = 600_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128
    private const val MAX_CIPHERTEXT_BYTES = 64 * 1024 * 1024
    private const val HEADER_PREFIX_SIZE = 8 + 4 + 4 + 1 // magic + version + iter + saltLen

    private val random = SecureRandom()

    fun evaluatePasswordStrength(password: CharArray): PasswordStrength {
        if (password.size < 8) return PasswordStrength.WEAK
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        return when {
            password.size >= 12 && classes >= 3 -> PasswordStrength.STRONG
            password.size >= 8 && classes >= 2 -> PasswordStrength.MEDIUM
            else -> PasswordStrength.WEAK
        }
    }

    fun encrypt(
        plaintext: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): ByteArray {
        require(password.isNotEmpty()) { "Password must not be empty" }
        require(iterations in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) { "Invalid PBKDF2 iterations" }

        val salt = ByteArray(SALT_LENGTH).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }
        val keyBytes = deriveKey(password, salt, iterations)
        val secretKey = SecretKeySpec(keyBytes, "AES")

        val headerSize = MAGIC.size + 4 + 4 + 1 + salt.size + 1 + iv.size
        val header = ByteBuffer.allocate(headerSize).apply {
            put(MAGIC)
            putInt(FORMAT_VERSION)
            putInt(iterations)
            put(salt.size.toByte())
            put(salt)
            put(iv.size.toByte())
            put(iv)
        }.array()

        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(header)
            cipher.doFinal(plaintext)
        } finally {
            keyBytes.fill(0)
        }

        return ByteBuffer.allocate(header.size + 4 + ciphertext.size).apply {
            put(header)
            putInt(ciphertext.size)
            put(ciphertext)
        }.array()
    }

    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        if (password.isEmpty()) {
            throw BackupCryptoException.WrongPasswordOrCorruptedException("Password must not be empty")
        }
        if (data.size < HEADER_PREFIX_SIZE) {
            throw BackupCryptoException.InvalidFormatException("Backup file is too short")
        }

        val buffer = ByteBuffer.wrap(data)
        val magic = ByteArray(MAGIC.size)
        buffer.get(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw BackupCryptoException.InvalidFormatException("Unrecognized backup file magic header")
        }

        val version = buffer.int
        if (version != FORMAT_VERSION) {
            throw BackupCryptoException.UnsupportedVersionException(version, FORMAT_VERSION)
        }

        val iterations = buffer.int
        if (iterations !in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
            throw BackupCryptoException.InvalidFormatException("Invalid PBKDF2 iteration count: $iterations")
        }

        val saltLen = buffer.get().toInt() and 0xFF
        if (saltLen < 8 || saltLen > 64 || buffer.remaining() < saltLen + 1) {
            throw BackupCryptoException.InvalidFormatException("Invalid salt length: $saltLen")
        }
        val salt = ByteArray(saltLen)
        buffer.get(salt)

        val ivLen = buffer.get().toInt() and 0xFF
        if (ivLen < 12 || ivLen > 32 || buffer.remaining() < ivLen + 4) {
            throw BackupCryptoException.InvalidFormatException("Invalid IV length: $ivLen")
        }
        val iv = ByteArray(ivLen)
        buffer.get(iv)

        val headerEnd = buffer.position()
        val header = data.copyOfRange(0, headerEnd)

        val cipherLen = buffer.int
        if (cipherLen <= 16 || cipherLen > MAX_CIPHERTEXT_BYTES || buffer.remaining() < cipherLen) {
            throw BackupCryptoException.InvalidFormatException("Truncated or invalid ciphertext length")
        }
        if (buffer.remaining() != cipherLen) {
            throw BackupCryptoException.InvalidFormatException("Unexpected trailing data in backup file")
        }
        val ciphertext = ByteArray(cipherLen)
        buffer.get(ciphertext)

        val keyBytes = deriveKey(password, salt, iterations)
        val secretKey = SecretKeySpec(keyBytes, "AES")
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(header)
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw BackupCryptoException.WrongPasswordOrCorruptedException(
                "Wrong password or corrupted backup data",
                e,
            )
        } catch (e: GeneralSecurityException) {
            throw BackupCryptoException.WrongPasswordOrCorruptedException(
                "Failed to decrypt backup data",
                e,
            )
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            } catch (_: Throwable) {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            }
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

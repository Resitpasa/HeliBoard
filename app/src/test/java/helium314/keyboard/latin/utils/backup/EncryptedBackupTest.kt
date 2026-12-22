// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.backup

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EncryptedBackupTest {
    private val testIterations = EncryptedBackupCrypto.MIN_PBKDF2_ITERATIONS

    @Test
    fun encryptDecrypt_roundTripPreservesBytes() {
        val plain = """{"hello":"dünya","themes":3,"macros":2}""".toByteArray(Charsets.UTF_8)
        val password = "Strong!Password2026".toCharArray()
        val encrypted = EncryptedBackupCrypto.encrypt(plain, password, iterations = testIterations)
        assertFalse(encrypted.contentEquals(plain))
        val decrypted = EncryptedBackupCrypto.decrypt(encrypted, password)
        assertContentEquals(plain, decrypted)
    }

    @Test
    fun decrypt_wrongPasswordFailsClearly() {
        val encrypted = EncryptedBackupCrypto.encrypt(
            "secret-backup-payload".toByteArray(Charsets.UTF_8),
            "CorrectHorse1!".toCharArray(),
            iterations = testIterations,
        )
        assertFailsWith<BackupCryptoException.WrongPasswordOrCorruptedException> {
            EncryptedBackupCrypto.decrypt(encrypted, "WrongHorse1!".toCharArray())
        }
    }

    @Test
    fun decrypt_versionMismatchThrowsUnsupportedVersion() {
        val encrypted = EncryptedBackupCrypto.encrypt(
            "payload".toByteArray(Charsets.UTF_8),
            "Password123!".toCharArray(),
            iterations = testIterations,
        )
        val tampered = encrypted.copyOf()
        // Version sits right after 8-byte magic header.
        ByteBuffer.wrap(tampered).putInt(EncryptedBackupCrypto.MAGIC.size, 99)
        val ex = assertFailsWith<BackupCryptoException.UnsupportedVersionException> {
            EncryptedBackupCrypto.decrypt(tampered, "Password123!".toCharArray())
        }
        assertEquals(99, ex.foundVersion)
    }

    @Test
    fun decrypt_corruptedOrBadMagicThrowsError() {
        val badMagic = "NOTBACKUP12345678901234567890".toByteArray(Charsets.US_ASCII)
        assertFailsWith<BackupCryptoException.InvalidFormatException> {
            EncryptedBackupCrypto.decrypt(badMagic, "pwd".toCharArray())
        }

        val encrypted = EncryptedBackupCrypto.encrypt(
            "payload".toByteArray(Charsets.UTF_8),
            "Password123!".toCharArray(),
            iterations = testIterations,
        )
        // Flip a byte inside the ciphertext body.
        val corrupted = encrypted.copyOf()
        corrupted[corrupted.lastIndex] = (corrupted[corrupted.lastIndex].toInt() xor 0xFF).toByte()
        assertFailsWith<BackupCryptoException.WrongPasswordOrCorruptedException> {
            EncryptedBackupCrypto.decrypt(corrupted, "Password123!".toCharArray())
        }

        // Truncated file.
        assertFailsWith<BackupCryptoException.InvalidFormatException> {
            EncryptedBackupCrypto.decrypt(encrypted.copyOf(10), "Password123!".toCharArray())
        }
    }

    @Test
    fun passwordStrength_classifiesCorrectly() {
        assertEquals(PasswordStrength.WEAK, EncryptedBackupCrypto.evaluatePasswordStrength("12345".toCharArray()))
        assertEquals(PasswordStrength.MEDIUM, EncryptedBackupCrypto.evaluatePasswordStrength("Abcdef12".toCharArray()))
        assertEquals(PasswordStrength.STRONG, EncryptedBackupCrypto.evaluatePasswordStrength("Abcdef12!@#\$".toCharArray()))
    }

    @Test
    fun secretFilter_andPathSafety_excludeSecretsAndTraversal() {
        assertTrue(EncryptedBackupManager.isSecretPreference("ai_api_key", "sk-123"))
        assertTrue(EncryptedBackupManager.isSecretPreference("secure_ai_api_key", "enc_v2_abc"))
        assertTrue(EncryptedBackupManager.isSecretPreference("random_pref", "enc_v2_xyz"))
        assertTrue(EncryptedBackupManager.isSecretPreference("telegram_bot_token", "123:abc"))
        assertFalse(EncryptedBackupManager.isSecretPreference("keyboard_height", 100))

        assertTrue(EncryptedBackupManager.isSafeThemeRelativePath("custom_themes/dark.json"))
        assertTrue(EncryptedBackupManager.isSafeThemeRelativePath("custom_theme_images/bg.png"))
        assertFalse(EncryptedBackupManager.isSafeThemeRelativePath("../evil.json"))
        assertFalse(EncryptedBackupManager.isSafeThemeRelativePath("custom_themes/../../evil.json"))
        assertFalse(EncryptedBackupManager.isSafeThemeRelativePath("/etc/passwd"))
        assertFalse(EncryptedBackupManager.isSafeThemeRelativePath("other_dir/file.txt"))
    }
}

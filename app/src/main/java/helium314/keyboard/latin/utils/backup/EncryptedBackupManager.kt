// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.backup

import android.content.Context
import android.content.SharedPreferences
import android.provider.UserDictionary
import android.util.Base64
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.MacroAction
import helium314.keyboard.latin.utils.customization.PresetTheme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class BackupPrefEntry(
    val type: String, // boolean, int, long, float, string, string_set
    val value: String,
    val stringSet: List<String>? = null,
)

@Serializable
data class BackupDictionaryWord(
    val word: String,
    val frequency: Int = 250,
    val shortcut: String? = null,
    val locale: String? = null,
)

@Serializable
data class BackupBinaryFile(
    val relativePath: String,
    val base64Content: String,
)

@Serializable
data class EncryptedBackupPayload(
    val payloadSchemaVersion: Int = CURRENT_SCHEMA,
    val createdAt: Long = 0L,
    val preferences: Map<String, BackupPrefEntry> = emptyMap(),
    val protectedPreferences: Map<String, BackupPrefEntry> = emptyMap(),
    val customThemesJson: String? = null,
    val customThemeFiles: List<BackupBinaryFile> = emptyList(),
    val dictionaryWords: List<BackupDictionaryWord> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA = 1
    }
}

data class RestoreSummary(
    val restoredPreferences: Int,
    val restoredThemes: Int,
    val restoredThemeFiles: Int,
    val restoredWords: Int,
    val restoredMacros: Int,
)

object EncryptedBackupManager {
    const val MAX_BACKUP_FILE_BYTES = 64 * 1024 * 1024
    private const val CUSTOM_THEMES_FILE = "custom_themes.json"
    private val ALLOWED_THEME_DIRS = listOf("custom_themes", "custom_theme_images")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val SECRET_KEY_EXACT = setOf(
        Settings.PREF_AI_API_KEY_ALIAS,
        "ai_api_key",
        "telegram_bot_token",
        "secure_ai_api_key",
    )

    private val SECRET_KEY_FRAGMENTS = listOf(
        "api_key",
        "apikey",
        "bot_token",
        "secret",
        "password",
        "credential",
        "auth_token",
        "access_token",
        "private_key",
    )

    /** Returns true if a preference key or value represents sensitive data that must never be backed up. */
    fun isSecretPreference(key: String, value: Any?): Boolean {
        val lower = key.lowercase()
        if (lower.startsWith("secure_")) return true
        if (lower in SECRET_KEY_EXACT) return true
        if (SECRET_KEY_FRAGMENTS.any { lower.contains(it) }) return true
        if (value is String && value.startsWith("enc_v2_")) return true
        return false
    }

    /** Rejects absolute paths, traversal segments, and unexpected roots before touching disk. */
    fun isSafeThemeRelativePath(relativePath: String): Boolean {
        if (relativePath.isBlank()) return false
        if (relativePath.startsWith("/") || relativePath.contains("\\") || relativePath.contains("\u0000")) return false
        val segments = relativePath.split("/")
        if (segments.size < 2) return false
        if (segments.any { it.isBlank() || it == "." || it == ".." }) return false
        return segments.first() in ALLOWED_THEME_DIRS
    }

    suspend fun exportToStream(
        context: Context,
        outputStream: OutputStream,
        password: CharArray,
    ): RestoreSummary = withContext(Dispatchers.IO) {
        val payload = buildPayload(context)
        val plainBytes = json.encodeToString(EncryptedBackupPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        val encrypted = EncryptedBackupCrypto.encrypt(plainBytes, password)
        outputStream.use { it.write(encrypted) }
        summarizePayload(payload)
    }

    suspend fun importFromStream(
        context: Context,
        inputStream: InputStream,
        password: CharArray,
    ): RestoreSummary = withContext(Dispatchers.IO) {
        val encryptedBytes = readBounded(inputStream, MAX_BACKUP_FILE_BYTES)
        val plainBytes = EncryptedBackupCrypto.decrypt(encryptedBytes, password)
        val payload = try {
            json.decodeFromString(EncryptedBackupPayload.serializer(), String(plainBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            throw BackupCryptoException.InvalidFormatException("Corrupted backup payload JSON", e)
        }
        validatePayload(payload)
        applyPayloadAtomically(context, payload)
    }

    fun validatePayload(payload: EncryptedBackupPayload) {
        if (payload.payloadSchemaVersion != EncryptedBackupPayload.CURRENT_SCHEMA) {
            throw BackupCryptoException.UnsupportedVersionException(
                payload.payloadSchemaVersion,
                EncryptedBackupPayload.CURRENT_SCHEMA,
            )
        }
        payload.customThemesJson?.let { raw ->
            try {
                json.decodeFromString(ListSerializer(PresetTheme.serializer()), raw)
            } catch (e: Exception) {
                throw BackupCryptoException.InvalidFormatException("Invalid custom_themes.json inside backup", e)
            }
        }
        payload.customThemeFiles.forEach { file ->
            if (!isSafeThemeRelativePath(file.relativePath)) {
                throw BackupCryptoException.InvalidFormatException("Unsafe file path in backup: ${file.relativePath}")
            }
            try {
                Base64.decode(file.base64Content, Base64.DEFAULT)
            } catch (e: Exception) {
                throw BackupCryptoException.InvalidFormatException("Corrupted theme asset in backup: ${file.relativePath}", e)
            }
        }
    }

    private fun buildPayload(context: Context): EncryptedBackupPayload {
        val prefsMap = collectPreferences(context.prefs())
        val protectedPrefsMap = collectPreferences(context.protectedPrefs())

        val protectedFilesDir = DeviceProtectedUtils.getFilesDir(context)
        val customThemesFile = File(protectedFilesDir, CUSTOM_THEMES_FILE).takeIf { it.isFile }
            ?: File(context.filesDir, CUSTOM_THEMES_FILE).takeIf { it.isFile }
        val customThemesJson = customThemesFile?.readText(Charsets.UTF_8)

        val themeFiles = mutableListOf<BackupBinaryFile>()
        val roots = listOf(protectedFilesDir, context.filesDir).distinctBy { it.canonicalPath }
        roots.forEach { root ->
            ALLOWED_THEME_DIRS.forEach { dirName ->
                val dir = File(root, dirName)
                if (!dir.isDirectory) return@forEach
                dir.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                    if (isSafeThemeRelativePath(rel) && themeFiles.none { it.relativePath == rel }) {
                        val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
                        themeFiles.add(BackupBinaryFile(relativePath = rel, base64Content = b64))
                    }
                }
            }
        }

        val words = readUserDictionaryWords(context)
        return EncryptedBackupPayload(
            payloadSchemaVersion = EncryptedBackupPayload.CURRENT_SCHEMA,
            createdAt = System.currentTimeMillis(),
            preferences = prefsMap,
            protectedPreferences = protectedPrefsMap,
            customThemesJson = customThemesJson,
            customThemeFiles = themeFiles,
            dictionaryWords = words,
        )
    }

    private fun collectPreferences(prefs: SharedPreferences): Map<String, BackupPrefEntry> {
        val out = linkedMapOf<String, BackupPrefEntry>()
        prefs.all.forEach { (key, value) ->
            if (value == null || isSecretPreference(key, value)) return@forEach
            val entry = when (value) {
                is Boolean -> BackupPrefEntry("boolean", value.toString())
                is Int -> BackupPrefEntry("int", value.toString())
                is Long -> BackupPrefEntry("long", value.toString())
                is Float -> BackupPrefEntry("float", value.toString())
                is String -> BackupPrefEntry("string", value)
                is Set<*> -> BackupPrefEntry("string_set", "", value.filterIsInstance<String>())
                else -> null
            }
            if (entry != null) out[key] = entry
        }
        return out
    }

    private fun readUserDictionaryWords(context: Context): List<BackupDictionaryWord> {
        val result = mutableListOf<BackupDictionaryWord>()
        runCatching {
            val projection = arrayOf(
                UserDictionary.Words.WORD,
                UserDictionary.Words.FREQUENCY,
                UserDictionary.Words.SHORTCUT,
                UserDictionary.Words.LOCALE,
            )
            context.contentResolver.query(UserDictionary.Words.CONTENT_URI, projection, null, null, null)?.use { c ->
                val wordIdx = c.getColumnIndexOrThrow(UserDictionary.Words.WORD)
                val freqIdx = c.getColumnIndexOrThrow(UserDictionary.Words.FREQUENCY)
                val shortIdx = c.getColumnIndexOrThrow(UserDictionary.Words.SHORTCUT)
                val locIdx = c.getColumnIndexOrThrow(UserDictionary.Words.LOCALE)
                while (c.moveToNext()) {
                    val word = c.getString(wordIdx) ?: continue
                    result.add(
                        BackupDictionaryWord(
                            word = word,
                            frequency = c.getInt(freqIdx).coerceIn(1, 255),
                            shortcut = c.getString(shortIdx),
                            locale = c.getString(locIdx),
                        )
                    )
                }
            }
        }.onFailure {
            Log.w("EncryptedBackupManager", "Could not read user dictionary: ${it.message}")
        }
        return result
    }

    private fun applyPayloadAtomically(context: Context, payload: EncryptedBackupPayload): RestoreSummary {
        // Restore preferences while preserving existing SecureKeyStore entries untouched.
        val restoredPrefs = applyPreferences(context.prefs(), payload.preferences) +
            applyPreferences(context.protectedPrefs(), payload.protectedPreferences)

        val targetRoot = DeviceProtectedUtils.getFilesDir(context)
        var restoredThemes = 0
        payload.customThemesJson?.let { raw ->
            val parsed = json.decodeFromString(ListSerializer(PresetTheme.serializer()), raw)
            restoredThemes = parsed.size
            val target = File(targetRoot, CUSTOM_THEMES_FILE)
            val tmp = File(targetRoot, "$CUSTOM_THEMES_FILE.tmp")
            tmp.writeText(raw, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(raw, Charsets.UTF_8)
                tmp.delete()
            }
        }

        var restoredThemeFiles = 0
        val canonicalRoot = targetRoot.canonicalFile
        payload.customThemeFiles.forEach { asset ->
            val dest = File(targetRoot, asset.relativePath)
            val canonicalDest = dest.canonicalFile
            if (!canonicalDest.path.startsWith(canonicalRoot.path + File.separator)) return@forEach
            dest.parentFile?.mkdirs()
            val bytes = Base64.decode(asset.base64Content, Base64.DEFAULT)
            dest.writeBytes(bytes)
            restoredThemeFiles++
        }

        var restoredWords = 0
        payload.dictionaryWords.forEach { entry ->
            runCatching {
                val locale = entry.locale?.takeIf { it.isNotBlank() }?.let { java.util.Locale.forLanguageTag(it) }
                UserDictionary.Words.addWord(context, entry.word, entry.frequency.coerceIn(1, 255), entry.shortcut, locale)
                restoredWords++
            }.onFailure {
                Log.w("EncryptedBackupManager", "Could not restore dictionary word: ${it.message}")
            }
        }

        val restoredMacros = countMacros(payload)
        runCatching { CustomizationManager.refresh(context) }
        runCatching { KeyboardSwitcher.getInstance().setThemeNeedsReload() }

        return RestoreSummary(
            restoredPreferences = restoredPrefs,
            restoredThemes = restoredThemes,
            restoredThemeFiles = restoredThemeFiles,
            restoredWords = restoredWords,
            restoredMacros = restoredMacros,
        )
    }

    private fun applyPreferences(prefs: SharedPreferences, entries: Map<String, BackupPrefEntry>): Int {
        var count = 0
        prefs.edit {
            entries.forEach { (key, entry) ->
                if (isSecretPreference(key, entry.value)) return@forEach
                when (entry.type) {
                    "boolean" -> entry.value.toBooleanStrictOrNull()?.let { putBoolean(key, it); count++ }
                    "int" -> entry.value.toIntOrNull()?.let { putInt(key, it); count++ }
                    "long" -> entry.value.toLongOrNull()?.let { putLong(key, it); count++ }
                    "float" -> entry.value.toFloatOrNull()?.let { putFloat(key, it); count++ }
                    "string" -> { putString(key, entry.value); count++ }
                    "string_set" -> entry.stringSet?.let { putStringSet(key, it.toSet()); count++ }
                }
            }
        }
        return count
    }

    private fun summarizePayload(payload: EncryptedBackupPayload): RestoreSummary {
        val themes = payload.customThemesJson?.let { raw ->
            runCatching { json.decodeFromString(ListSerializer(PresetTheme.serializer()), raw).size }.getOrDefault(0)
        } ?: 0
        return RestoreSummary(
            restoredPreferences = payload.preferences.size + payload.protectedPreferences.size,
            restoredThemes = themes,
            restoredThemeFiles = payload.customThemeFiles.size,
            restoredWords = payload.dictionaryWords.size,
            restoredMacros = countMacros(payload),
        )
    }

    private fun countMacros(payload: EncryptedBackupPayload): Int {
        val raw = payload.protectedPreferences[Settings.PREF_MACROS_JSON]?.value
            ?: payload.preferences[Settings.PREF_MACROS_JSON]?.value
            ?: Defaults.PREF_MACROS_JSON
        return runCatching { json.decodeFromString(ListSerializer(MacroAction.serializer()), raw).size }.getOrDefault(0)
    }

    private fun readBounded(inputStream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        inputStream.use { ins ->
            while (true) {
                val read = ins.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw BackupCryptoException.InvalidFormatException("Backup file exceeds maximum supported size")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }
}

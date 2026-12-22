package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object LocalBackupManager {
    const val BACKUP_PATH = "/storage/emulated/0/Download/OpenBoard_Backup.json"
    private const val SCHEMA = 1
    private const val MAX_BACKUP_BYTES = 4 * 1024 * 1024
    private const val PREF_RESTORE_PROMPTED = "local_backup_restore_prompted"
    private val serializerJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    data class RestoreResult(val restoredPreferences: Int, val restoredThemes: Int)

    fun exportJson(context: Context): String {
        val prefs = context.prefs()
        val values = JSONObject()
        prefs.all.forEach { (key, value) ->
            if (!isSecret(key) && value != null) values.put(key, encodePreference(value))
        }
        val themes = serializerJson.encodeToString(
            ListSerializer(PresetTheme.serializer()),
            PresetThemeRepository.loadCustomThemes(context),
        )
        return JSONObject()
            .put("schemaVersion", SCHEMA)
            .put("createdAt", System.currentTimeMillis())
            .put("preferences", values)
            .put("customThemes", JSONArray(themes))
            .toString(2)
    }

    suspend fun save(context: Context): File = withContext(Dispatchers.IO) {
        val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "")
        val destination = File(directory, "OpenBoard_Backup.json")
        val temporary = File(directory, "OpenBoard_Backup.json.tmp")
        require(directory.exists() || directory.mkdirs()) { "İndirilenler klasörü açılamadı." }
        val bytes = exportJson(context).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BACKUP_BYTES) { "Yedek dosyası izin verilen boyutu aşıyor." }
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(destination)) {
            destination.writeBytes(bytes)
            temporary.delete()
        }
        destination
    }

    suspend fun restore(context: Context, json: String): RestoreResult = withContext(Dispatchers.IO) {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Yedek dosyası çok büyük." }
        val root = JSONObject(json)
        require(root.optInt("schemaVersion", SCHEMA) == SCHEMA) { "Bu yedek sürümü desteklenmiyor." }
        val values = root.optJSONObject("preferences") ?: JSONObject()
        val editor = context.prefs().edit()
        var restored = 0
        values.keys().forEach { key ->
            if (isSecret(key) || key == PREF_RESTORE_PROMPTED) return@forEach
            val item = values.optJSONObject(key) ?: return@forEach
            val value = item.opt("value")
            when (item.optString("type")) {
                "boolean" -> if (value is Boolean) { editor.putBoolean(key, value); restored++ }
                "int" -> if (value is Number) { editor.putInt(key, value.toInt()); restored++ }
                "long" -> if (value is Number) { editor.putLong(key, value.toLong()); restored++ }
                "float" -> if (value is Number) { editor.putFloat(key, value.toFloat()); restored++ }
                "string" -> if (value is String) { editor.putString(key, value); restored++ }
                "stringSet" -> if (value is JSONArray) {
                    editor.putStringSet(key, (0 until value.length()).map { value.optString(it) }.toSet())
                    restored++
                }
            }
        }
        editor.apply()
        val themeArray = root.optJSONArray("customThemes") ?: JSONArray()
        val themes = (0 until themeArray.length()).mapNotNull { index ->
            runCatching { PresetThemeRepository.parseThemeJson(themeArray.getJSONObject(index).toString()) }.getOrNull()
        }
        themes.forEach { PresetThemeRepository.saveCustomTheme(context, it) }
        CustomizationManager.refresh(context)
        RestoreResult(restored, themes.size)
    }

    suspend fun restoreFromDisk(context: Context): RestoreResult = withContext(Dispatchers.IO) {
        val file = File(BACKUP_PATH)
        require(file.isFile && file.length() <= MAX_BACKUP_BYTES) { "Yerel yedek bulunamadı veya boyutu geçersiz." }
        restore(context, file.readText(Charsets.UTF_8))
    }

    fun backupExists(): Boolean = File(BACKUP_PATH).isFile

    fun shouldSuggestRestore(context: Context): Boolean = backupExists() && !context.prefs().getBoolean(PREF_RESTORE_PROMPTED, false) &&
        context.prefs().all.keys.none { key -> !isSecret(key) && !key.startsWith("secure_") }

    fun markRestorePrompted(context: Context) {
        context.prefs().edit().putBoolean(PREF_RESTORE_PROMPTED, true).apply()
    }

    fun exportDefaultProfile(context: Context): String {
        val root = JSONObject(exportJson(context))
        root.put("profileName", "HeliBoard varsayılan profili")
        return root.toString(2)
    }

    suspend fun loadDefaultProfile(context: Context): RestoreResult {
        val raw = context.assets.open("default_profile.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return restore(context, raw)
    }

    private fun encodePreference(value: Any): JSONObject = when (value) {
        is Boolean -> JSONObject().put("type", "boolean").put("value", value)
        is Int -> JSONObject().put("type", "int").put("value", value)
        is Long -> JSONObject().put("type", "long").put("value", value)
        is Float -> JSONObject().put("type", "float").put("value", value.toDouble())
        is String -> JSONObject().put("type", "string").put("value", value)
        is Set<*> -> JSONObject().put("type", "stringSet").put("value", JSONArray(value.filterIsInstance<String>()))
        else -> JSONObject().put("type", "unsupported")
    }

    private fun isSecret(key: String): Boolean = key.contains("api_key", true) || key.contains("token", true) ||
        key.startsWith("secure_", true) || key.contains("password", true)
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.graphics.Color
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class PresetTheme(
    val id: String,
    val name: String,
    val description: String = "",
    val imageUrl: String = "",
    val previewUrl: String = "",
    val colors: Map<String, String> = emptyMap(),
)

object PresetThemeRepository {
    const val INDEX_URL = "https://raw.githubusercontent.com/Resitpasa/HeliBoard/main/themes/index.json"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())

    private fun httpsUrl(url: String): URL {
        val parsed = URL(url.trim())
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("Yalnızca HTTPS adresleri destekleniyor.")
        }
        return parsed
    }

    private fun readResponse(url: String, maxBytes: Int? = null): ByteArray {
        var conn: HttpURLConnection? = null
        try {
            conn = (httpsUrl(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json,image/*,*/*")
                setRequestProperty("User-Agent", "OpenBoard")
            }
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val input = conn.inputStream
            val out = java.io.ByteArrayOutputStream()
            input.use { ins ->
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = ins.read(buf)
                    if (read <= 0) break
                    total += read
                    if (maxBytes != null && total > maxBytes) throw IllegalStateException("Dosya çok büyük.")
                    out.write(buf, 0, read)
                }
            }
            return out.toByteArray()
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchThemes(): List<PresetTheme> {
        val raw = readResponse(INDEX_URL, maxBytes = 2 * 1024 * 1024).toString(Charsets.UTF_8)
        return json.decodeFromString(ListSerializer(PresetTheme.serializer()), raw)
    }

    private fun downloadImage(imageUrl: String): ByteArray {
        if (imageUrl.isBlank()) throw IllegalArgumentException("Tema görsel adresi boş.")
        val bytes = readResponse(imageUrl, maxBytes = 15 * 1024 * 1024)
        if (bytes.isEmpty()) throw IllegalStateException("İndirilen görsel boş.")
        return bytes
    }

    /** Downloads a theme preview image (PNG/JPG) for the theme cards. */
    fun downloadPreviewBytes(previewUrl: String): ByteArray {
        if (previewUrl.isBlank()) throw IllegalArgumentException("Önizleme görsel adresi boş.")
        return readResponse(previewUrl, maxBytes = 6 * 1024 * 1024)
    }

    private fun normalizeColorKey(key: String): String = when (key.trim().lowercase()) {
        "background", "keyboard_background" -> KeyboardTheme.COLOR_BACKGROUND
        "keys", "key", "key_background" -> KeyboardTheme.COLOR_KEYS
        "functional_keys", "functionalkeys", "functional" -> KeyboardTheme.COLOR_FUNCTIONAL_KEYS
        "spacebar", "space_bar" -> KeyboardTheme.COLOR_SPACEBAR
        "text", "key_text" -> KeyboardTheme.COLOR_TEXT
        "hint_text", "hinttext" -> KeyboardTheme.COLOR_HINT_TEXT
        "accent", "accent_color" -> KeyboardTheme.COLOR_ACCENT
        "suggestion_text", "suggestiontext", "suggestions" -> KeyboardTheme.COLOR_SUGGESTION_TEXT
        "spacebar_text", "spacebartext" -> KeyboardTheme.COLOR_SPACEBAR_TEXT
        "gesture", "gesture_trail" -> KeyboardTheme.COLOR_GESTURE
        else -> key.trim().lowercase()
    }

    private fun parseColor(value: String): Int? {
        val v = value.trim()
        if (v.isEmpty()) return null
        return try {
            when {
                v.startsWith("#") && v.length == 4 -> {
                    val r = v[1]
                    val g = v[2]
                    val b = v[3]
                    Color.parseColor("#FF$r$r$g$g$b$b")
                }
                v.startsWith("#") && v.length == 9 -> Color.parseColor(v)
                else -> Color.parseColor(v)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildColorSettings(theme: PresetTheme): List<ColorSetting> =
        theme.colors.mapNotNull { (key, value) ->
            parseColor(value)?.let { ColorSetting(normalizeColorKey(key), false, it) }
        }

    /**
     * Downloads the theme image and applies it as keyboard background, then saves theme colors
     * both as a user color theme in prefs and in CustomizationManager.
     */
    suspend fun applyTheme(context: Context, theme: PresetTheme): String {
        val appContext = context.applicationContext
        val bytes = withContext(Dispatchers.IO) { downloadImage(theme.imageUrl) }
        return withContext(Dispatchers.Main) {
            val prefs = appContext.prefs()
            val themeName = "preset_${theme.id}"
            val safeId = theme.id.ifBlank { "theme" }

            val dayFile = Settings.getCustomBackgroundFile(appContext, false, false)
            val nightFile = Settings.getCustomBackgroundFile(appContext, true, false)
            dayFile.parentFile?.mkdirs()
            dayFile.writeBytes(bytes)
            nightFile.writeBytes(bytes)
            Settings.clearCachedBackgroundImages()

            val colorSettings = buildColorSettings(theme)
            if (colorSettings.isNotEmpty()) {
                KeyboardTheme.writeUserColors(prefs, themeName, colorSettings)
            }
            val colorsJson = json.encodeToString(mapSerializer, theme.colors)
            prefs.edit()
                .putString(Settings.PREF_THEME_COLORS, if (colorSettings.isNotEmpty()) themeName else "light")
                .putString(Settings.PREF_THEME_COLORS_NIGHT, if (colorSettings.isNotEmpty()) themeName else "dark")
                .putString(Settings.PREF_ANIMATED_BACKGROUND_URI, dayFile.absolutePath)
                .apply()

            CustomizationManager.saveAppliedPresetTheme(
                appContext,
                safeId,
                themeName,
                colorsJson,
                dayFile.absolutePath,
            )
            // Reload keyboard theme/background if the keyboard is currently attached.
            runCatching { helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().setThemeNeedsReload() }
            themeName
        }
    }

    fun friendlyError(context: Context, error: Throwable): String {
        val msg = error.message.orEmpty()
        return when (error) {
            is java.net.UnknownHostException,
            is java.net.ConnectException,
            is java.net.SocketTimeoutException -> context.getString(helium314.keyboard.latin.R.string.complaint_error_network)
            else -> msg.ifBlank { error.javaClass.simpleName }
        }
    }
}

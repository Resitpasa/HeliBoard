// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.util.Base64
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class PresetTheme(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val description: String = "",
    val imageUrl: String = "",
    val previewUrl: String = "",
    val colors: Map<String, String> = emptyMap(),
    val category: String = "",
    val community: Boolean = false,
    // Optional remote statistics; local device statistics are merged on top.
    val downloads: Int = 0,
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
)

@Serializable
data class ThemeStats(
    val downloads: Int = 0,
    val ratingSum: Int = 0,
    val ratingCount: Int = 0,
    val myRating: Int = 0,
) {
    val averageRating: Double
        get() = if (ratingCount > 0) ratingSum.toDouble() / ratingCount else 0.0
}

@Serializable
data class ThemeReview(
    val id: String,
    val themeId: String,
    val stars: Int,
    val comment: String = "",
    val createdAt: Long = 0L,
)

data class AppliedThemeSnapshot(
    val dayPath: String,
    val nightPath: String,
    val dayBytes: ByteArray?,
    val nightBytes: ByteArray?,
    val preferenceValues: Map<String, Any?>,
    val appliedPresetState: CustomizationManager.AppliedPresetState,
)

object PresetThemeRepository {
    const val INDEX_URL = "https://raw.githubusercontent.com/Resitpasa/HeliBoard/main/themes/index.json"
    private const val PREF_CUSTOM_THEMES = "custom_user_themes"
    private const val CUSTOM_THEMES_FILE = "custom_themes.json"
    private const val MAX_THEME_JSON_BYTES = 1024 * 1024
    private const val MAX_THEME_NAME_LENGTH = 80
    private const val MAX_THEME_DESCRIPTION_LENGTH = 500
    private const val PREF_THEME_STATS = "theme_stats_json"
    private const val PREF_THEME_REVIEWS = "theme_reviews_json"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val prettyJson = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true; prettyPrint = true }
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())
    private val listSerializer = ListSerializer(PresetTheme.serializer())
    private val statsSerializer = MapSerializer(String.serializer(), ThemeStats.serializer())
    private val reviewsSerializer = ListSerializer(ThemeReview.serializer())

    private fun httpsUrl(url: String): URL {
        val parsed = URL(url.trim())
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("Yalnızca HTTPS adresleri destekleniyor.")
        }
        if (parsed.host.isBlank() || parsed.userInfo != null) {
            throw IllegalArgumentException("HTTPS adresi geçersiz.")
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
            if (!conn.url.protocol.equals("https", ignoreCase = true)) {
                throw IllegalArgumentException("HTTPS dışına yönlendirme engellendi.")
            }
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

    fun decodeBoundedBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > 8192 || bounds.outHeight > 8192) return null
        if (bounds.outWidth.toLong() * bounds.outHeight > 16_000_000L) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(bounds.outWidth, bounds.outHeight) / 2048))
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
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

    private fun isLocalImagePath(url: String): Boolean =
        url.startsWith("/") || url.startsWith("file://")

    fun isSafeLocalImage(context: Context, url: String): Boolean = runCatching {
        if (!isLocalImagePath(url)) false else {
            val path = if (url.startsWith("file://")) Uri.parse(url).path.orEmpty() else url
            val root = File(DeviceProtectedUtils.getFilesDir(context), "custom_theme_images").canonicalFile
            File(path).canonicalFile.path.startsWith(root.path + File.separator)
        }
    }.getOrDefault(false)

    private fun readLocalImage(context: Context, url: String): ByteArray {
        val path = if (url.startsWith("file://")) Uri.parse(url).path.orEmpty() else url
        val file = File(path)
        val root = File(DeviceProtectedUtils.getFilesDir(context), "custom_theme_images").canonicalFile
        val canonical = file.canonicalFile
        if (!canonical.path.startsWith(root.path + File.separator) || !canonical.isFile) {
            throw IllegalArgumentException("Tema görselinin konumu güvenli değil.")
        }
        if (canonical.length() > 8L * 1024 * 1024) throw IllegalArgumentException("Tema görseli çok büyük.")
        return canonical.readBytes()
    }

    /** Generates a gradient background from theme colors when no image is available. */
    private fun generateBackgroundBytes(colors: Map<String, String>): ByteArray {
        val w = 720
        val h = 1280
        val bg = parseColor(colors["background"] ?: "") ?: Color.parseColor("#101322")
        val keys = parseColor(colors["keys"] ?: "") ?: Color.parseColor("#252C5A")
        val accent = parseColor(colors["accent"] ?: "") ?: Color.parseColor("#8A6BFF")
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(bg, keys, accent),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /**
     * Applies a theme: uses the theme image (remote download or local file), or generates a
     * gradient from the palette if no image exists. Saves colors as a user color theme.
     */
    suspend fun applyTheme(context: Context, theme: PresetTheme): String {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            val background = when {
                theme.imageUrl.isBlank() -> generateBackgroundBytes(theme.colors)
                isLocalImagePath(theme.imageUrl) -> readLocalImage(appContext, theme.imageUrl)
                else -> downloadImage(theme.imageUrl)
            }
            val day = Settings.getCustomBackgroundFile(appContext, false, false)
            val night = Settings.getCustomBackgroundFile(appContext, true, false)
            day.parentFile?.mkdirs()
            night.parentFile?.mkdirs()
            day.writeBytes(background)
            night.writeBytes(background)
        }
        return withContext(Dispatchers.Main) {
            val prefs = appContext.prefs()
            val themeName = "preset_${theme.id}"
            val safeId = theme.id.ifBlank { "theme" }

            val dayFile = Settings.getCustomBackgroundFile(appContext, false, false)
            val nightFile = Settings.getCustomBackgroundFile(appContext, true, false)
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
            recordDownload(appContext, safeId)
            // Reload keyboard theme/background if the keyboard is currently attached.
            runCatching { helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().setThemeNeedsReload() }
            themeName
        }
    }

    suspend fun captureAppliedTheme(context: Context): AppliedThemeSnapshot = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val day = Settings.getCustomBackgroundFile(appContext, false, false)
        val night = Settings.getCustomBackgroundFile(appContext, true, false)
        val prefs = appContext.prefs()
        val keys = listOf(Settings.PREF_THEME_COLORS, Settings.PREF_THEME_COLORS_NIGHT, Settings.PREF_ANIMATED_BACKGROUND_URI)
        AppliedThemeSnapshot(
            dayPath = day.absolutePath,
            nightPath = night.absolutePath,
            dayBytes = day.takeIf { it.isFile && it.length() <= 8L * 1024 * 1024 }?.readBytes(),
            nightBytes = night.takeIf { it.isFile && it.length() <= 8L * 1024 * 1024 }?.readBytes(),
            preferenceValues = keys.associateWith { prefs.all[it] },
            appliedPresetState = CustomizationManager.getAppliedPresetState(appContext),
        )
    }

    suspend fun restoreAppliedTheme(context: Context, snapshot: AppliedThemeSnapshot) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            fun restoreFile(path: String, bytes: ByteArray?) {
                val file = File(path)
                if (bytes == null) file.delete() else {
                    file.parentFile?.mkdirs()
                    file.writeBytes(bytes)
                }
            }
            restoreFile(snapshot.dayPath, snapshot.dayBytes)
            restoreFile(snapshot.nightPath, snapshot.nightBytes)
        }
        withContext(Dispatchers.Main) {
            val editor = appContext.prefs().edit()
            snapshot.preferenceValues.forEach { (key, value) ->
                if (value == null) editor.remove(key) else when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            editor.apply()
            CustomizationManager.restoreAppliedPresetState(appContext, snapshot.appliedPresetState)
            Settings.clearCachedBackgroundImages()
            CustomizationManager.refresh(appContext)
        }
    }

    // --- User-created / imported themes ---

    fun loadCustomThemes(context: Context): List<PresetTheme> {
        val file = File(DeviceProtectedUtils.getFilesDir(context), CUSTOM_THEMES_FILE)
        val fromFile = if (file.isFile && file.length() <= MAX_THEME_JSON_BYTES) {
            runCatching { json.decodeFromString(listSerializer, file.readText(Charsets.UTF_8)) }.getOrNull()
        } else null
        if (fromFile != null) return fromFile
        val raw = DeviceProtectedUtils.getSharedPreferences(context).getString(PREF_CUSTOM_THEMES, null)
            ?: return emptyList()
        val migrated = runCatching { json.decodeFromString(listSerializer, raw) }.getOrDefault(emptyList())
        if (migrated.isNotEmpty()) saveCustomThemes(context, migrated)
        return migrated
    }

    private fun saveCustomThemes(context: Context, themes: List<PresetTheme>) {
        val raw = json.encodeToString(listSerializer, themes)
        DeviceProtectedUtils.getSharedPreferences(context).edit()
            .putString(PREF_CUSTOM_THEMES, raw)
            .apply()
        val dir = DeviceProtectedUtils.getFilesDir(context)
        val destination = File(dir, CUSTOM_THEMES_FILE)
        val temporary = File(dir, "$CUSTOM_THEMES_FILE.tmp")
        temporary.writeText(raw, Charsets.UTF_8)
        if (!temporary.renameTo(destination)) {
            destination.writeText(raw, Charsets.UTF_8)
            temporary.delete()
        }
    }

    suspend fun saveCustomTheme(context: Context, theme: PresetTheme) = withContext(Dispatchers.IO) {
        val safeId = theme.id.takeIf { it.startsWith("custom_") || it.startsWith("imported_") }
            ?: "custom_${UUID.randomUUID()}"
        val safeTheme = theme.copy(
            schemaVersion = 1,
            id = safeId,
            name = theme.name.trim().take(MAX_THEME_NAME_LENGTH).ifBlank { "Özel tema" },
            description = theme.description.take(MAX_THEME_DESCRIPTION_LENGTH),
        )
        val existing = loadCustomThemes(context).filterNot { it.id == safeTheme.id }
        saveCustomThemes(context, listOf(safeTheme) + existing)
    }

    suspend fun deleteCustomTheme(context: Context, id: String) = withContext(Dispatchers.IO) {
        saveCustomThemes(context, loadCustomThemes(context).filterNot { it.id == id })
    }

    /** Moves/saves a theme in the community gallery section. */
    suspend fun markThemeCommunity(context: Context, theme: PresetTheme): PresetTheme {
        val shared = theme.copy(community = true)
        saveCustomTheme(context, shared)
        return shared
    }

    fun loadCommunityThemes(context: Context): List<PresetTheme> =
        loadCustomThemes(context).filter { it.community }

    fun loadPrivateCustomThemes(context: Context): List<PresetTheme> =
        loadCustomThemes(context).filterNot { it.community }

    // --- Download counters, ratings and reviews (stored locally) ---

    fun loadThemeStats(context: Context): Map<String, ThemeStats> {
        val raw = DeviceProtectedUtils.getSharedPreferences(context)
            .getString(PREF_THEME_STATS, null) ?: return emptyMap()
        return runCatching { json.decodeFromString(statsSerializer, raw) }.getOrDefault(emptyMap())
    }

    private fun saveThemeStats(context: Context, stats: Map<String, ThemeStats>) {
        DeviceProtectedUtils.getSharedPreferences(context).edit()
            .putString(PREF_THEME_STATS, json.encodeToString(statsSerializer, stats))
            .apply()
    }

    fun getThemeStats(context: Context, themeId: String): ThemeStats =
        loadThemeStats(context)[themeId] ?: ThemeStats()

    /** Merges local statistics with optional remote values shipped in the theme index. */
    fun mergedStats(theme: PresetTheme, local: ThemeStats?): ThemeStats {
        val l = local ?: ThemeStats()
        val remoteCount = theme.ratingCount.coerceAtLeast(0)
        val remoteSum = (theme.rating.coerceIn(0.0, 5.0) * remoteCount).toInt()
        return ThemeStats(
            downloads = l.downloads + theme.downloads.coerceAtLeast(0),
            ratingSum = l.ratingSum + remoteSum,
            ratingCount = l.ratingCount + remoteCount,
            myRating = l.myRating,
        )
    }

    fun recordDownload(context: Context, themeId: String) {
        if (themeId.isBlank()) return
        val all = loadThemeStats(context).toMutableMap()
        val current = all[themeId] ?: ThemeStats()
        all[themeId] = current.copy(downloads = current.downloads + 1)
        saveThemeStats(context, all)
    }

    fun loadReviews(context: Context): List<ThemeReview> {
        val raw = DeviceProtectedUtils.getSharedPreferences(context)
            .getString(PREF_THEME_REVIEWS, null) ?: return emptyList()
        return runCatching { json.decodeFromString(reviewsSerializer, raw) }.getOrDefault(emptyList())
    }

    fun getReviewsForTheme(context: Context, themeId: String): List<ThemeReview> =
        loadReviews(context).filter { it.themeId == themeId }.sortedByDescending { it.createdAt }

    private fun saveReviews(context: Context, reviews: List<ThemeReview>) {
        DeviceProtectedUtils.getSharedPreferences(context).edit()
            .putString(PREF_THEME_REVIEWS, json.encodeToString(reviewsSerializer, reviews))
            .apply()
    }

    /**
     * Adds a star rating + optional comment. If the user already rated this theme on the device,
     * the previous rating is replaced instead of counted twice.
     */
    fun submitReview(context: Context, themeId: String, stars: Int, comment: String): ThemeStats {
        val safeStars = stars.coerceIn(1, 5)
        val allStats = loadThemeStats(context).toMutableMap()
        val current = allStats[themeId] ?: ThemeStats()
        val newStats = if (current.myRating > 0) {
            current.copy(ratingSum = current.ratingSum - current.myRating + safeStars, myRating = safeStars)
        } else {
            current.copy(ratingSum = current.ratingSum + safeStars, ratingCount = current.ratingCount + 1, myRating = safeStars)
        }
        allStats[themeId] = newStats
        saveThemeStats(context, allStats)

        val reviews = loadReviews(context).toMutableList()
        val existing = reviews.indexOfFirst { it.themeId == themeId && it.id.startsWith("local_") }
        val review = ThemeReview(
            id = "local_${System.currentTimeMillis()}",
            themeId = themeId,
            stars = safeStars,
            comment = comment.trim(),
            createdAt = System.currentTimeMillis(),
        )
        if (existing >= 0) reviews[existing] = review else reviews.add(review)
        saveReviews(context, reviews)
        return newStats
    }

    /** Copies a picked image into the app-private directory and returns the saved file. */
    fun copyImageToAppStorage(context: Context, uri: Uri): File {
        val dir = File(DeviceProtectedUtils.getFilesDir(context), "custom_theme_images").apply { mkdirs() }
        val file = File(dir, "custom_${UUID.randomUUID()}.img")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Görsel okunamadı.")
        input.use { ins -> file.outputStream().use { outs ->
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val count = ins.read(buffer)
                if (count < 0) break
                total += count
                require(total <= 8L * 1024 * 1024) { "Görsel dosyası çok büyük." }
                outs.write(buffer, 0, count)
            }
        } }
        if (file.length() == 0L) throw IllegalStateException("Seçilen görsel boş.")
        return file
    }

    private fun hex(r: Int, g: Int, b: Int): String =
        String.format("#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

    private fun mixColor(a: Int, b: Int, t: Float): Int {
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a)
        val br = Color.red(b); val bg = Color.green(b); val bb = Color.blue(b)
        return Color.rgb(
            (ar + (br - ar) * t).toInt(),
            (ag + (bg - ag) * t).toInt(),
            (ab + (bb - ab) * t).toInt(),
        )
    }

    private fun scaleColor(c: Int, factor: Float): Int = Color.rgb(
        (Color.red(c) * factor).toInt().coerceIn(0, 255),
        (Color.green(c) * factor).toInt().coerceIn(0, 255),
        (Color.blue(c) * factor).toInt().coerceIn(0, 255),
    )

    /**
     * Extracts a keyboard palette from an image: average + dominant color bucket for the
     * background/key tones, most saturated bucket for the accent, contrast-aware text color.
     */
    fun extractPaletteFromBitmap(bitmap: Bitmap): Map<String, String> {
        val size = 48
        val scaled = Bitmap.createScaledBitmap(bitmap, size, size, true)
        val pixels = IntArray(size * size)
        scaled.getPixels(pixels, 0, size, 0, 0, size, size)
        if (scaled !== bitmap) scaled.recycle()

        var sumR = 0L; var sumG = 0L; var sumB = 0L
        val buckets = HashMap<Int, LongArray>() // key -> [count, sumR, sumG, sumB]
        var bestAccent = Color.rgb(138, 107, 255)
        var bestAccentScore = -1.0f
        for (p in pixels) {
            val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
            sumR += r; sumG += g; sumB += b
            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            val acc = buckets.getOrPut(key) { LongArray(4) }
            acc[0]++
            acc[1] += r; acc[2] += g; acc[3] += b
            val max = maxOf(r, g, b).toFloat()
            val min = minOf(r, g, b).toFloat()
            val sat = if (max <= 0f) 0f else (max - min) / max
            val score = sat * (0.4f + max / 255f)
            if (score > bestAccentScore) {
                bestAccentScore = score
                bestAccent = Color.rgb(r, g, b)
            }
        }
        val count = pixels.size.coerceAtLeast(1)
        val avgColor = Color.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        val dominantEntry = buckets.values.maxByOrNull { it[0] }
        val dominant = if (dominantEntry != null && dominantEntry[0] > 0) {
            val c = dominantEntry[0].toFloat()
            Color.rgb((dominantEntry[1] / c).toInt(), (dominantEntry[2] / c).toInt(), (dominantEntry[3] / c).toInt())
        } else avgColor

        // Blend average and dominant to avoid overly extreme palettes.
        val base = mixColor(dominant, avgColor, 0.25f)
        val accentBase = if (bestAccentScore < 0.12) Color.rgb(138, 107, 255) else bestAccent
        val accent = mixColor(accentBase, Color.WHITE, 0.12f)

        val bg = scaleColor(base, 0.30f)
        val keys = scaleColor(base, 0.52f)
        val functional = mixColor(keys, accent, 0.35f)
        val spacebar = mixColor(keys, accent, 0.10f)
        val text = Color.rgb(245, 247, 252)
        val hint = mixColor(text, keys, 0.35f)
        val suggestionText = text
        val spacebarText = mixColor(text, accent, 0.15f)
        return linkedMapOf(
            "background" to hex(Color.red(bg), Color.green(bg), Color.blue(bg)),
            "keys" to hex(Color.red(keys), Color.green(keys), Color.blue(keys)),
            "functional_keys" to hex(Color.red(functional), Color.green(functional), Color.blue(functional)),
            "spacebar" to hex(Color.red(spacebar), Color.green(spacebar), Color.blue(spacebar)),
            "text" to hex(Color.red(text), Color.green(text), Color.blue(text)),
            "hint_text" to hex(Color.red(hint), Color.green(hint), Color.blue(hint)),
            "accent" to hex(Color.red(accent), Color.green(accent), Color.blue(accent)),
            "suggestion_text" to hex(Color.red(suggestionText), Color.green(suggestionText), Color.blue(suggestionText)),
            "spacebar_text" to hex(Color.red(spacebarText), Color.green(spacebarText), Color.blue(spacebarText)),
            "gesture" to hex(Color.red(accent), Color.green(accent), Color.blue(accent)),
        )
    }

    fun isValidHexColor(value: String): Boolean =
        Regex("^#?[0-9a-fA-F]{6}$").matches(value.trim())

    fun normalizeHexColor(value: String): String {
        val v = value.trim()
        return if (v.startsWith("#")) v.uppercase() else "#${v.uppercase()}"
    }

    /** Builds a full palette from the four primary colors the user can edit. */
    fun buildPalette(background: String, keys: String, text: String, accent: String): Map<String, String> {
        val bg = parseColor(background) ?: throw IllegalArgumentException("Geçersiz arka plan rengi: $background")
        val key = parseColor(keys) ?: throw IllegalArgumentException("Geçersiz tuş rengi: $keys")
        val txt = parseColor(text) ?: throw IllegalArgumentException("Geçersiz yazı rengi: $text")
        val acc = parseColor(accent) ?: throw IllegalArgumentException("Geçersiz vurgu rengi: $accent")
        val functional = mixColor(key, acc, 0.35f)
        val spacebar = mixColor(key, acc, 0.10f)
        val hint = mixColor(txt, key, 0.35f)
        val spacebarText = mixColor(txt, acc, 0.15f)
        return linkedMapOf(
            "background" to hex(Color.red(bg), Color.green(bg), Color.blue(bg)),
            "keys" to hex(Color.red(key), Color.green(key), Color.blue(key)),
            "functional_keys" to hex(Color.red(functional), Color.green(functional), Color.blue(functional)),
            "spacebar" to hex(Color.red(spacebar), Color.green(spacebar), Color.blue(spacebar)),
            "text" to hex(Color.red(txt), Color.green(txt), Color.blue(txt)),
            "hint_text" to hex(Color.red(hint), Color.green(hint), Color.blue(hint)),
            "accent" to hex(Color.red(acc), Color.green(acc), Color.blue(acc)),
            "suggestion_text" to hex(Color.red(txt), Color.green(txt), Color.blue(txt)),
            "spacebar_text" to hex(Color.red(spacebarText), Color.green(spacebarText), Color.blue(spacebarText)),
            "gesture" to hex(Color.red(acc), Color.green(acc), Color.blue(acc)),
        )
    }

    fun createCustomTheme(
        name: String,
        colors: Map<String, String>,
        imageFile: File?,
    ): PresetTheme {
        val id = "custom_${System.currentTimeMillis()}"
        val localPath = imageFile?.absolutePath.orEmpty()
        return PresetTheme(
            id = id,
            name = name.trim(),
            description = "Kullanıcı tarafından oluşturulan özel tema.",
            imageUrl = localPath,
            previewUrl = localPath,
            colors = colors,
            category = CATEGORY_CUSTOM,
        )
    }

    const val CATEGORY_ALL = "all"
    const val CATEGORY_ANIME = "anime"
    const val CATEGORY_NATURE = "nature"
    const val CATEGORY_NEON = "neon"
    const val CATEGORY_MINIMAL = "minimal"
    const val CATEGORY_DARK = "dark"
    const val CATEGORY_CUSTOM = "custom"

    /** Normalizes an explicit category string to one of the known category ids. */
    fun normalizeCategory(value: String): String {
        val v = value.trim().lowercase()
        return when (v) {
            CATEGORY_ALL, "tümü", "tumu" -> CATEGORY_ALL
            CATEGORY_ANIME, "anime" -> CATEGORY_ANIME
            CATEGORY_NATURE, "doğa", "doga", "nature" -> CATEGORY_NATURE
            CATEGORY_NEON, "neon" -> CATEGORY_NEON
            CATEGORY_MINIMAL, "minimal" -> CATEGORY_MINIMAL
            CATEGORY_DARK, "karanlık", "karanlik", "dark" -> CATEGORY_DARK
            CATEGORY_CUSTOM, "özel", "ozel", "custom" -> CATEGORY_CUSTOM
            else -> ""
        }
    }

    /** Returns the category for a theme, inferring one from its metadata when not set. */
    fun categoryOf(theme: PresetTheme): String {
        val explicit = normalizeCategory(theme.category)
        if (explicit.isNotEmpty() && explicit != CATEGORY_ALL) return explicit
        if (theme.community || theme.id.startsWith("custom_") || theme.id.startsWith("imported_")) {
            return CATEGORY_CUSTOM
        }
        val text = "${theme.id} ${theme.name} ${theme.description}".lowercase()
        fun hasAny(vararg words: String) = words.any { text.contains(it) }
        return when {
            hasAny("neon", "cyberpunk", "synthwave", "rgb", "glow", "ışıltı", "isilti", "elektrik") -> CATEGORY_NEON
            hasAny("anime", "manga", "kawaii", "sakura", "pastel", "chibi", "waifu", "shonen") -> CATEGORY_ANIME
            hasAny("minimal", "monokrom", "sade", "gri", "beyaz", "temiz", "antrasit", "bulut") -> CATEGORY_MINIMAL
            hasAny("gece", "karanlık", "karanlik", "siyah", "dark", "uzay", "lacivert", "yarısı", "yarisi") -> CATEGORY_DARK
            hasAny(
                "orman", "doğa", "doga", "deniz", "okyanus", "gün batımı", "gun batimi", "toprak",
                "yosun", "bahçe", "bahce", "yaprak", "çiçek", "cicek", "kum", "zeytin", "karpuz",
                "ananas", "gök", "gok", "bulut", "kar ", "kar_", "menekşe", "menekshe", "zümrüt",
                "zumrut", "mercan", "sardunya", "krizantem", "lavanta", "nane", "kızıl", "kizil",
                "mevsim", "seftali", "şeftali", "krem", "vanilya", "kahve", "erik", "karanfil",
                "safir", "turkuaz", "cam", "göbeği", "gobegi", "fıstık", "fistik", "bahar"
            ) -> CATEGORY_NATURE
            else -> CATEGORY_DARK
        }
    }

    fun categoryLabel(category: String): String = when (normalizeCategory(category)) {
        CATEGORY_ANIME -> "Anime"
        CATEGORY_NATURE -> "Doğa"
        CATEGORY_NEON -> "Neon"
        CATEGORY_MINIMAL -> "Minimal"
        CATEGORY_DARK -> "Karanlık"
        CATEGORY_CUSTOM -> "Özel"
        else -> "Tümü"
    }

    fun themeToJson(theme: PresetTheme, shareable: Boolean = false): String {
        val t = if (shareable) {
            theme.copy(
                imageUrl = if (isLocalImagePath(theme.imageUrl)) "" else theme.imageUrl,
                previewUrl = if (isLocalImagePath(theme.previewUrl)) "" else theme.previewUrl,
                community = false,
                downloads = 0,
                rating = 0.0,
                ratingCount = 0,
            )
        } else theme
        return prettyJson.encodeToString(PresetTheme.serializer(), t)
    }

    const val THEME_LINK_PREFIX = "openboard://theme/"

    /** Encodes a theme as a compact URL-safe payload (gzip + base64url) for QR/deep links. */
    fun encodeThemePayload(theme: PresetTheme): String {
        val raw = json.encodeToString(
            PresetTheme.serializer(), theme.copy(
                imageUrl = if (isLocalImagePath(theme.imageUrl)) "" else theme.imageUrl,
                previewUrl = if (isLocalImagePath(theme.previewUrl)) "" else theme.previewUrl,
                community = false,
                downloads = 0,
                rating = 0.0,
                ratingCount = 0,
            )
        ).toByteArray(Charsets.UTF_8)
        val gzipped = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(raw) }
        }.toByteArray()
        val data = if (gzipped.size < raw.size) gzipped else raw
        return Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun buildThemeLink(theme: PresetTheme): String = "$THEME_LINK_PREFIX${encodeThemePayload(theme)}"

    private fun decodePayloadBytes(payload: String): ByteArray? {
        if (payload.length > MAX_THEME_JSON_BYTES * 2) return null
        val variants = listOf(
            Base64.URL_SAFE or Base64.NO_WRAP,
            Base64.DEFAULT,
        )
        for (flags in variants) {
            val decoded = runCatching { Base64.decode(payload, flags) }.getOrNull()
            if (decoded != null) return decoded
        }
        return null
    }

    private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        input.use { stream ->
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                require(output.size() + count <= limit) { "Tema verisi çok büyük." }
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    /** Imports a theme from an openboard://theme/ deep link, QR payload, JSON or HTTPS URL. */
    suspend fun importThemeFromPayload(input: String): PresetTheme {
        var raw = input.trim()
        if (raw.startsWith("openboard://", ignoreCase = true)) {
            val prefix = THEME_LINK_PREFIX
            if (raw.startsWith(prefix, ignoreCase = true)) {
                raw = raw.substring(prefix.length)
            } else {
                val slash = raw.indexOf('/', "openboard://".length)
                if (slash < 0 || slash + 1 >= raw.length) {
                    throw IllegalArgumentException("Geçersiz tema bağlantısı.")
                }
                raw = raw.substring(slash + 1)
            }
            raw = raw.substringBefore('#').substringBefore('?')
            raw = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            raw = raw.trim()
        }
        if (raw.isEmpty()) throw IllegalArgumentException("Tema verisi boş.")
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return importThemeFromInput(raw)
        }
        if (raw.startsWith("{") || raw.startsWith("[")) {
            return parseThemeJson(raw)
        }
        val bytes = decodePayloadBytes(raw)
        if (bytes != null && bytes.isNotEmpty()) {
            val isGzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
            val jsonBytes = if (isGzip) {
                readLimited(GZIPInputStream(ByteArrayInputStream(bytes)), MAX_THEME_JSON_BYTES)
            } else bytes
            val text = jsonBytes.toString(Charsets.UTF_8)
            return parseThemeJson(text)
        }
        // Last resort: maybe it was URL-encoded JSON without the prefix
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        return parseThemeJson(decoded)
    }

    fun parseThemeJson(raw: String): PresetTheme {
        val text = raw.trim()
        if (text.isEmpty()) throw IllegalArgumentException("Tema JSON'u boş.")
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_THEME_JSON_BYTES) { "Tema verisi çok büyük." }
        val single = runCatching { json.decodeFromString(PresetTheme.serializer(), text) }.getOrNull()
        val parsed = single ?: runCatching { json.decodeFromString(listSerializer, text) }.getOrNull()?.firstOrNull()
            ?: throw IllegalArgumentException("Geçersiz tema JSON'u.")
        if (parsed.colors.isEmpty()) throw IllegalArgumentException("Tema renk paleti eksik.")
        val id = parsed.id.ifBlank { "imported_${System.currentTimeMillis()}" }
        val name = parsed.name.ifBlank { id }
        val preview = parsed.previewUrl.ifBlank { parsed.imageUrl }
        require(name.length <= MAX_THEME_NAME_LENGTH) { "Tema adı çok uzun." }
        require(parsed.description.length <= MAX_THEME_DESCRIPTION_LENGTH) { "Tema açıklaması çok uzun." }
        require(parsed.colors.size <= 32 && parsed.colors.all { it.key.length <= 64 && it.value.length <= 32 }) {
            "Tema renk bilgisi geçersiz."
        }
        val allowedColorKeys = setOf(
            "background", "keyboard_background", "keys", "key", "key_background", "functional_keys",
            "functionalkeys", "functional", "spacebar", "space_bar", "text", "key_text", "hint_text",
            "hinttext", "accent", "accent_color", "suggestion_text", "suggestiontext", "suggestions",
            "spacebar_text", "spacebartext", "gesture", "gesture_trail",
        )
        val safeColors = parsed.colors.filter { (key, value) ->
            key.trim().lowercase() in allowedColorKeys && parseColor(value) != null
        }
        require(safeColors.isNotEmpty()) { "Tema renk paleti geçersiz." }
        listOf(parsed.imageUrl, preview).filter { it.isNotBlank() }.forEach { imageUrl ->
            require(imageUrl.length <= 2048) { "Tema görsel adresi çok uzun." }
            require(imageUrl.startsWith("https://", ignoreCase = true)) {
                "İçe aktarılan tema görsellerinde yalnızca HTTPS adresleri kullanılabilir."
            }
            httpsUrl(imageUrl)
        }
        return parsed.copy(schemaVersion = 1, id = id, name = name, previewUrl = preview, colors = safeColors)
    }

    /** Imports a theme from either a raw JSON string or an HTTPS URL returning JSON. */
    suspend fun importThemeFromInput(input: String): PresetTheme {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("URL veya JSON girin.")
        val raw = withContext(Dispatchers.IO) {
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                readResponse(trimmed, maxBytes = 1024 * 1024).toString(Charsets.UTF_8)
            } else trimmed
        }
        return parseThemeJson(raw)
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

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.customization

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.ai.AiAssistantClient
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.json.JSONObject

/**
 * Natural-language configuration agent.
 * - Generates a complete keyboard theme JSON via the configured AI model and saves/applies it.
 * - Applies common settings changes described in Turkish natural language (works offline too).
 */
object AiConfigAgent {
    private const val THEME_SYSTEM_PROMPT = "Bir klavye teması oluştur. Sadece geçerli JSON döndür, açıklama veya markdown kullanma. " +
        "Şema: {\"name\":\"Türkçe ad\",\"description\":\"kısa açıklama\",\"colors\":{\"background\":\"#RRGGBB\",\"keys\":\"#RRGGBB\",\"text\":\"#RRGGBB\",\"accent\":\"#RRGGBB\"}}. Kontrastı okunaklı tut."

    suspend fun generateAndApplyTheme(context: Context, prompt: String): PresetTheme {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Lütfen tema isteğinizi yazın.")
        val result = AiAssistantClient.requestJson(context, THEME_SYSTEM_PROMPT, trimmed)
        if (!result.ok) throw IllegalStateException(result.error ?: "Yapay zeka isteği başarısız.")
        val parsed = parseThemeResponse(result.text, trimmed)
        val theme = PresetTheme(
            id = "custom_${System.currentTimeMillis()}",
            name = parsed.name.ifBlank { "Yapay zekâ teması" },
            description = parsed.description,
            imageUrl = "",
            previewUrl = "",
            colors = parsed.colors,
        )
        PresetThemeRepository.saveCustomTheme(context, theme)
        PresetThemeRepository.applyTheme(context, theme)
        return theme
    }

    private data class ThemeResult(val name: String, val colors: Map<String, String>, val description: String)

    private fun parseThemeResponse(raw: String, instruction: String): ThemeResult {
        val rootText = extractJsonObject(raw)
        val root = rootText?.let { runCatching { JSONObject(it) }.getOrNull() }
        val colorObject = root?.optJSONObject("colors") ?: root
        val aliases = mapOf(
            "background" to listOf("background", "keyboard_background"),
            "keys" to listOf("keys", "key", "key_color", "key_background"),
            "text" to listOf("text", "key_text", "text_color"),
            "accent" to listOf("accent", "accent_color", "functional_keys"),
        )
        fun color(vararg keys: String): String? = keys.asSequence()
            .mapNotNull { colorObject?.optString(it)?.takeIf { value -> value.isNotBlank() } }
            .firstOrNull()?.let(PresetThemeRepository::normalizeHexColor)
            ?.takeIf(PresetThemeRepository::isValidHexColor)

        val defaults = fallbackPalette(instruction)
        val suppliedBackground = color(*aliases.getValue("background").toTypedArray())
        val suppliedKeys = color(*aliases.getValue("keys").toTypedArray())
        val suppliedText = color(*aliases.getValue("text").toTypedArray())
        val suppliedAccent = color(*aliases.getValue("accent").toTypedArray())
        val background = suppliedBackground ?: defaults.getValue("background")
        val keys = suppliedKeys ?: defaults.getValue("keys")
        val text = suppliedText ?: defaults.getValue("text")
        val accent = suppliedAccent ?: defaults.getValue("accent")
        val complete = PresetThemeRepository.buildPalette(background, keys, text, accent)
        val fallbackUsed = root == null || listOf(suppliedBackground, suppliedKeys, suppliedText, suppliedAccent).any { it == null }
        val name = root?.optString("name")?.trim().orEmpty().take(80).ifBlank { fallbackThemeName(instruction) }
        val description = if (fallbackUsed) {
            "İstekten güvenli bir renk paleti oluşturuldu; yanıt eksik veya geçersiz olduğundan yedek renkler kullanıldı."
        } else root?.optString("description")?.trim().orEmpty().take(500)
            .ifBlank { "Yapay zekâ ile oluşturulan özel tema." }
        return ThemeResult(name, complete, description)
    }

    private fun extractJsonObject(raw: String): String? {
        val cleaned = raw.trim()
            .replace(Regex("(?is)^\\s*```(?:json)?\\s*"), "")
            .replace(Regex("(?is)\\s*```\\s*$"), "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end < start) return null
        return cleaned.substring(start, end + 1)
    }

    private fun fallbackPalette(instruction: String): Map<String, String> = colorPaletteFor(instruction.lowercase())
        ?: PresetThemeRepository.buildPalette("#101322", "#252C5A", "#F5F7FC", "#8A6BFF")

    private fun fallbackThemeName(instruction: String): String = when {
        instruction.contains("gece", true) -> "Gece teması"
        instruction.contains("orman", true) || instruction.contains("yeşil", true) -> "Orman teması"
        instruction.contains("neon", true) -> "Neon teması"
        instruction.contains("anime", true) -> "Anime teması"
        instruction.contains("mor", true) -> "Mor tema"
        else -> "Yapay zekâ teması"
    }

    /**
     * Parses Turkish natural-language instructions and applies matching preferences.
     * Returns a Turkish summary of the applied changes.
     */
    private data class SettingSpec(
        val key: String,
        val kotlinName: String,
        val type: String,
        val range: IntRange? = null,
        val allowed: List<String> = emptyList(),
        val floatRange: ClosedFloatingPointRange<Float>? = null,
    )

    private val settingSpecs = listOf(
        SettingSpec(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, "PREF_KEYBOARD_ANIMATIONS_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_ANIMATED_BACKGROUND_ENABLED, "PREF_ANIMATED_BACKGROUND_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_ANIMATED_BACKGROUND_TYPE, "PREF_ANIMATED_BACKGROUND_TYPE", "String", allowed = listOf("gradient", "particles", "image_loop", "stars", "gif", "none")),
        SettingSpec(Settings.PREF_ANIMATED_BACKGROUND_SPEED, "PREF_ANIMATED_BACKGROUND_SPEED", "Int", 0..100),
        SettingSpec(Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, "PREF_ANIMATED_BACKGROUND_INTENSITY", "Int", 0..100),
        SettingSpec(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, "PREF_KEY_PRESS_ANIMATION_STYLE", "String", allowed = listOf("none", "ripple", "neon_glow", "scale_bounce", "fade_wave", "wave", "particle_burst", "depth_3d")),
        SettingSpec(Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, "PREF_KEY_PRESS_ANIMATION_INTENSITY", "Int", 0..100),
        SettingSpec(Settings.PREF_KEY_PRESS_ANIMATION_SPEED, "PREF_KEY_PRESS_ANIMATION_SPEED", "Int", 0..100),
        SettingSpec(Settings.PREF_KEY_RGB_ENABLED, "PREF_KEY_RGB_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_KEY_RGB_SPEED, "PREF_KEY_RGB_SPEED", "Int", 0..100),
        SettingSpec(Settings.PREF_GLASS_MODE_ENABLED, "PREF_GLASS_MODE_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_GLASS_BLUR, "PREF_GLASS_BLUR", "Int", 0..100),
        SettingSpec(Settings.PREF_GLASS_ALPHA, "PREF_GLASS_ALPHA", "Int", 0..100),
        SettingSpec(Settings.PREF_KEY_SHAPE, "PREF_KEY_SHAPE", "String", allowed = listOf("square", "rounded", "capsule", "hexagon")),
        SettingSpec(Settings.PREF_KEY_PREVIEW_ENABLED, "PREF_KEY_PREVIEW_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_KEY_PREVIEW_SIZE, "PREF_KEY_PREVIEW_SIZE", "String", allowed = listOf("small", "normal", "large")),
        SettingSpec(Settings.PREF_KEY_PREVIEW_STYLE, "PREF_KEY_PREVIEW_STYLE", "String", allowed = listOf("rounded", "square", "bubble")),
        SettingSpec(Settings.PREF_FONT_FAMILY, "PREF_FONT_FAMILY", "String", allowed = listOf("system", "monospace", "serif", "cursive")),
        SettingSpec(Settings.PREF_FONT_WEIGHT, "PREF_FONT_WEIGHT", "Int", 100..900),
        SettingSpec(Settings.PREF_KEYBOARD_TOTAL_HEIGHT, "PREF_KEYBOARD_TOTAL_HEIGHT", "Int", 60..150),
        SettingSpec(Settings.PREF_KEY_GAP_CUSTOM, "PREF_KEY_GAP_CUSTOM", "Int", 0..300),
        SettingSpec(Settings.PREF_ROW_GAP, "PREF_ROW_GAP", "Int", 0..300),
        SettingSpec(Settings.PREF_ONE_HANDED_CUSTOM_ENABLED, "PREF_ONE_HANDED_CUSTOM_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_ONE_HANDED_SIDE, "PREF_ONE_HANDED_SIDE", "String", allowed = listOf("left", "right")),
        SettingSpec(Settings.PREF_KEYBOARD_TRANSPARENCY, "PREF_KEYBOARD_TRANSPARENCY", "Int", 0..100),
        SettingSpec(Settings.PREF_BACKGROUND_DIM, "PREF_BACKGROUND_DIM", "Int", 0..100),
        SettingSpec(Settings.PREF_BACKGROUND_BLUR, "PREF_BACKGROUND_BLUR", "Int", 0..100),
        SettingSpec(Settings.PREF_SUGGESTION_BAR_VISIBLE, "PREF_SUGGESTION_BAR_VISIBLE", "Boolean"),
        SettingSpec(Settings.PREF_SOUND_ON, "PREF_SOUND_ON", "Boolean"),
        SettingSpec(Settings.PREF_VIBRATION_ENABLED, "PREF_VIBRATION_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_REDUCE_MOTION, "PREF_REDUCE_MOTION", "Boolean"),
        SettingSpec(Settings.PREF_AUTO_PALETTE_ENABLED, "PREF_AUTO_PALETTE_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_ONE_HANDED_TILT, "PREF_ONE_HANDED_TILT", "Int", 0..25),
        SettingSpec(Settings.PREF_ONE_HANDED_SCALE_CUSTOM, "PREF_ONE_HANDED_SCALE_CUSTOM", "Int", 50..100),
        SettingSpec(Settings.PREF_QUICK_STRIP_ENABLED, "PREF_QUICK_STRIP_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_QUICK_STRIP_ITEMS, "PREF_QUICK_STRIP_ITEMS", "String"),
        SettingSpec(Settings.PREF_QUICK_STRIP_HEIGHT, "PREF_QUICK_STRIP_HEIGHT", "Int", 60..180),
        SettingSpec(Settings.PREF_ENTER_KEY_STYLE, "PREF_ENTER_KEY_STYLE", "String", allowed = listOf("arrow", "text", "new_line")),
        SettingSpec(Settings.PREF_SOUND_PACK, "PREF_SOUND_PACK", "String", allowed = listOf("default", "blue_switch", "brown_switch", "red_switch", "pop", "typewriter")),
        SettingSpec(Settings.PREF_SOUND_PACK_VOLUME, "PREF_SOUND_PACK_VOLUME", "Int", 0..100),
        SettingSpec(Settings.PREF_VIBRATION_PATTERN, "PREF_VIBRATION_PATTERN", "String", allowed = listOf("default", "soft", "double_tap", "mechanical")),
        SettingSpec(Settings.PREF_SUGGESTION_BAR_HEIGHT, "PREF_SUGGESTION_BAR_HEIGHT", "Int", 60..160),
        SettingSpec(Settings.PREF_KEY_CORNER_RADIUS, "PREF_KEY_CORNER_RADIUS", "Int", 0..40),
        SettingSpec(Settings.PREF_KEY_BORDER_WIDTH, "PREF_KEY_BORDER_WIDTH", "Int", 0..10),
        SettingSpec(Settings.PREF_KEY_TRANSPARENCY, "PREF_KEY_TRANSPARENCY", "Int", 0..100),
        SettingSpec(Settings.PREF_ANIMATION_CURVE, "PREF_ANIMATION_CURVE", "String", allowed = listOf("linear", "ease_in", "ease_out", "ease_in_out", "spring")),
        SettingSpec(Settings.PREF_AI_ENABLED, "PREF_AI_ENABLED", "Boolean"),
        SettingSpec(Settings.PREF_AI_TEMPERATURE, "PREF_AI_TEMPERATURE", "Float", floatRange = 0f..2f),
        SettingSpec(Settings.PREF_AI_MAX_TOKENS, "PREF_AI_MAX_TOKENS", "Int", 1024..2048),
    )

    private val settingLabels = mapOf(
        Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED to "Klavye animasyonları",
        Settings.PREF_ANIMATED_BACKGROUND_ENABLED to "Hareketli arka plan",
        Settings.PREF_ANIMATED_BACKGROUND_TYPE to "Arka plan türü",
        Settings.PREF_ANIMATED_BACKGROUND_SPEED to "Arka plan hızı",
        Settings.PREF_ANIMATED_BACKGROUND_INTENSITY to "Arka plan yoğunluğu",
        Settings.PREF_KEY_PRESS_ANIMATION_STYLE to "Tuş basış efekti",
        Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY to "Tuş efekti yoğunluğu",
        Settings.PREF_KEY_PRESS_ANIMATION_SPEED to "Tuş efekti hızı",
        Settings.PREF_KEY_RGB_ENABLED to "RGB tuşlar",
        Settings.PREF_KEY_RGB_SPEED to "RGB hızı",
        Settings.PREF_GLASS_MODE_ENABLED to "Buzlu cam görünümü",
        Settings.PREF_GLASS_BLUR to "Cam bulanıklığı",
        Settings.PREF_GLASS_ALPHA to "Cam saydamlığı",
        Settings.PREF_KEY_SHAPE to "Tuş şekli",
        Settings.PREF_KEY_PREVIEW_ENABLED to "Tuş önizlemesi",
        Settings.PREF_KEY_PREVIEW_SIZE to "Tuş önizleme boyutu",
        Settings.PREF_KEY_PREVIEW_STYLE to "Tuş önizleme biçimi",
        Settings.PREF_FONT_FAMILY to "Yazı tipi",
        Settings.PREF_FONT_WEIGHT to "Yazı kalınlığı",
        Settings.PREF_KEYBOARD_TOTAL_HEIGHT to "Klavye yüksekliği",
        Settings.PREF_KEY_GAP_CUSTOM to "Tuş aralığı",
        Settings.PREF_ROW_GAP to "Satır aralığı",
        Settings.PREF_ONE_HANDED_CUSTOM_ENABLED to "Tek elle kullanım",
        Settings.PREF_ONE_HANDED_SIDE to "Tek el tarafı",
        Settings.PREF_KEYBOARD_TRANSPARENCY to "Klavye saydamlığı",
        Settings.PREF_BACKGROUND_DIM to "Arka plan karartma",
        Settings.PREF_BACKGROUND_BLUR to "Arka plan bulanıklığı",
        Settings.PREF_SUGGESTION_BAR_VISIBLE to "Öneri çubuğu",
        Settings.PREF_SOUND_ON to "Tuş sesi",
        Settings.PREF_VIBRATION_ENABLED to "Titreşim",
        Settings.PREF_REDUCE_MOTION to "Hareket azaltma",
        Settings.PREF_AUTO_PALETTE_ENABLED to "Otomatik renk paleti",
        Settings.PREF_ONE_HANDED_TILT to "Tek el eğimi",
        Settings.PREF_ONE_HANDED_SCALE_CUSTOM to "Tek el klavye boyutu",
        Settings.PREF_QUICK_STRIP_ENABLED to "Hızlı şerit",
        Settings.PREF_QUICK_STRIP_ITEMS to "Hızlı şerit metinleri",
        Settings.PREF_QUICK_STRIP_HEIGHT to "Hızlı şerit yüksekliği",
        Settings.PREF_ENTER_KEY_STYLE to "Enter tuşu biçimi",
        Settings.PREF_SOUND_PACK to "Tuş sesi paketi",
        Settings.PREF_SOUND_PACK_VOLUME to "Tuş sesi düzeyi",
        Settings.PREF_VIBRATION_PATTERN to "Titreşim biçimi",
        Settings.PREF_SUGGESTION_BAR_HEIGHT to "Öneri çubuğu yüksekliği",
        Settings.PREF_KEY_CORNER_RADIUS to "Tuş köşe yarıçapı",
        Settings.PREF_KEY_BORDER_WIDTH to "Tuş kenarlık kalınlığı",
        Settings.PREF_KEY_TRANSPARENCY to "Tuş saydamlığı",
        Settings.PREF_ANIMATION_CURVE to "Animasyon eğrisi",
        Settings.PREF_AI_ENABLED to "Yapay Zekâ Asistanı",
        Settings.PREF_AI_TEMPERATURE to "Yapay zekâ sıcaklığı",
        Settings.PREF_AI_MAX_TOKENS to "En fazla belirteç",
    )

    suspend fun applyNaturalLanguage(context: Context, instruction: String): String {
        val prompt = instruction.trim()
        if (prompt.isEmpty()) throw IllegalArgumentException("Lütfen bir ayar isteği yazın.")
        val prefs = context.prefs()
        if (!prefs.getBoolean(Settings.PREF_AI_ENABLED, Defaults.PREF_AI_ENABLED)) {
            throw IllegalStateException("Yapay Zeka Asistanı kapalı. Devam etmek için Yapay Zeka ayarlarından etkinleştirin.")
        }
        val schema = settingSpecs.joinToString("\n") { spec ->
            val allowed = if (spec.allowed.isEmpty()) "" else "; değerler: ${spec.allowed.joinToString() }"
            val range = spec.range?.let { "; aralık: ${it.first}..${it.last}" }
                ?: spec.floatRange?.let { "; aralık: ${it.start}..${it.endInclusive}" }.orEmpty()
            "- ${spec.key} (${spec.kotlinName}): ${spec.type}$range$allowed"
        }
        val system = "Ayarları eşle. Sadece geçerli JSON döndür, açıklama veya markdown kullanma. " +
            "Çıktı biçimi {\"settings\":{\"ayar_anahtarı\":değer}}. Yalnızca verilen anahtarları kullan.\n" + schema
        val response = AiAssistantClient.requestJson(context, system, prompt)
        if (!response.ok) throw IllegalStateException(response.error ?: "Yapay zekâ isteği başarısız.")
        val values = extractJsonObject(response.text)?.let { json ->
            runCatching { flattenSettings(JSONObject(json)) }.getOrNull()
        }.orEmpty()
        val applied = applySettingValues(context, values)
        if (applied.isNotEmpty()) return "Yapay zekâ ile uygulanan değişiklikler:\n" + applied.joinToString("\n") { "• $it" }

        val localResult = runCatching { applyNaturalLanguageLocally(context, prompt) }.getOrNull()
        if (localResult != null) {
            return "Yapay zekâ yanıtında desteklenen bir ayar bulunamadı; güvenli yerel eşleştirme kullanıldı.\n$localResult"
        }
        val fallback = context.prefs().edit()
            .putBoolean(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, Defaults.PREF_KEYBOARD_ANIMATIONS_ENABLED)
            .putBoolean(Settings.PREF_ANIMATED_BACKGROUND_ENABLED, Defaults.PREF_ANIMATED_BACKGROUND_ENABLED)
            .putBoolean(Settings.PREF_KEY_RGB_ENABLED, Defaults.PREF_KEY_RGB_ENABLED)
        fallback.apply()
        CustomizationManager.refresh(context)
        return "Yapay zekâ yanıtı çözümlenemedi; güvenli varsayılan animasyon ayarları uygulandı."
    }

    private fun flattenSettings(source: JSONObject): Map<String, Any?> {
        val values = linkedMapOf<String, Any?>()
        fun visit(key: String, value: Any?) {
            when (value) {
                is JSONObject -> value.keys().forEach { child -> visit(child, value.opt(child)) }
                is org.json.JSONArray -> Unit
                JSONObject.NULL -> Unit
                else -> values[key] = value
            }
        }
        source.keys().forEach { visit(it, source.opt(it)) }
        return values
    }

    private fun applySettingValues(context: Context, values: Map<String, Any?>): List<String> {
        val byName = settingSpecs.flatMap { spec -> listOf(spec.key to spec, spec.kotlinName to spec) }.toMap()
        val editor = context.prefs().edit()
        val changes = mutableListOf<String>()
        values.forEach { (name, raw) ->
            val spec = byName[name] ?: return@forEach
            if (raw == null) return@forEach
            val value: Any = when (spec.type) {
                "Boolean" -> parseBoolean(raw) ?: return@forEach
                "Int" -> parseNumber(raw)?.toInt()?.coerceIn(spec.range!!.first, spec.range.last) ?: return@forEach
                "Float" -> parseNumber(raw)?.toFloat()?.coerceIn(spec.floatRange?.start ?: 0f, spec.floatRange?.endInclusive ?: 100f)
                    ?: return@forEach
                "String" -> {
                    val candidate = raw.toString().trim().lowercase()
                    if (spec.allowed.isEmpty()) candidate.take(300).takeIf { it.isNotBlank() } ?: return@forEach
                    else spec.allowed.firstOrNull { it.equals(candidate, ignoreCase = true) } ?: return@forEach
                }
                else -> return@forEach
            }
            when (value) {
                is Boolean -> editor.putBoolean(spec.key, value)
                is Int -> editor.putInt(spec.key, value)
                is Float -> editor.putFloat(spec.key, value)
                is String -> editor.putString(spec.key, value)
            }
            changes += "${settingLabels[spec.key] ?: "Ayar"}: $value"
        }
        if (changes.isNotEmpty()) {
            editor.apply()
            CustomizationManager.refresh(context)
        }
        return changes
    }

    private fun parseBoolean(value: Any): Boolean? = when (value) {
        is Boolean -> value
        is Number -> value.toInt().takeIf { it == 0 || it == 1 }?.let { it == 1 }
        else -> when (value.toString().trim().lowercase()) {
            "true", "1", "evet", "açık", "acik" -> true
            "false", "0", "hayır", "hayir", "kapalı", "kapali" -> false
            else -> null
        }
    }

    private fun parseNumber(value: Any): Double? = when (value) {
        is Number -> value.toDouble().takeIf { it.isFinite() }
        else -> value.toString().trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private suspend fun applyNaturalLanguageLocally(context: Context, instruction: String): String {
        val text = instruction.trim()
        if (text.isEmpty()) throw IllegalArgumentException("Lütfen bir ayar isteği yazın.")
        val lower = text.lowercase()
        val prefs = context.prefs()
        val changes = mutableListOf<String>()

        fun has(vararg words: String) = words.any { lower.contains(it) }
        fun isOff() = has("kapat", "devre dışı", "durdur", "gizle", "iptal")
        fun isOn() = has("aç", "etkinleştir", "aktif", "göster")

        // Animations / background
        if (has("animasyon", "efekt")) {
            if (isOff()) {
                prefs.edit { putBoolean(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, false) }
                changes += "Klavye animasyonları kapatıldı"
            } else if (isOn()) {
                prefs.edit { putBoolean(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, true) }
                changes += "Klavye animasyonları açıldı"
            }
        }
        if (has("hareketli arka plan", "animasyonlu arka plan", "arka plan animasyonu")) {
            val enabled = !isOff()
            prefs.edit { putBoolean(Settings.PREF_ANIMATED_BACKGROUND_ENABLED, enabled) }
            changes += if (enabled) "Hareketli arka plan açıldı" else "Hareketli arka plan kapatıldı"
        }
        when {
            has("yıldız") -> { prefs.edit { putString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.STARS) }; changes += "Arka plan türü: Yıldızlar" }
            has("parçacık") && has("arka plan") -> { prefs.edit { putString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.PARTICLES) }; changes += "Arka plan türü: Parçacık" }
            has("gif") -> { prefs.edit { putString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.GIF) }; changes += "Arka plan türü: GIF" }
            has("döngü") -> { prefs.edit { putString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.IMAGE_LOOP) }; changes += "Arka plan türü: Döngü" }
            has("gradyan", "gradient") -> { prefs.edit { putString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.GRADIENT) }; changes += "Arka plan türü: Gradyan akışı" }
        }

        // Key press effect styles
        if (has("neon")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.NEON_GLOW) }; changes += "Tuş efekti: Neon parlama" }
        else if (has("parçacık patlaması", "patlama")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.PARTICLE_BURST) }; changes += "Tuş efekti: Parçacık patlaması" }
        else if (has("3b", "3d", "derinlik")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.DEPTH_3D) }; changes += "Tuş efekti: 3B derinlik" }
        else if (has("solma")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.FADE_WAVE) }; changes += "Tuş efekti: Solma dalgası" }
        else if (has("zıplama", "bounce")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.SCALE_BOUNCE) }; changes += "Tuş efekti: Zıplama" }
        else if (has("çoklu dalga")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.WAVE) }; changes += "Tuş efekti: Çoklu dalga" }
        else if (has("dalga", "ripple") && has("efekt", "tuş", "basış")) { prefs.edit { putString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.RIPPLE) }; changes += "Tuş efekti: Dalga" }

        // Toggles
        if (has("rgb", "gökkuşağı")) {
            val enabled = !isOff()
            prefs.edit { putBoolean(Settings.PREF_KEY_RGB_ENABLED, enabled) }
            changes += if (enabled) "RGB/gökkuşağı modu açıldı" else "RGB/gökkuşağı modu kapatıldı"
        }
        if (has("buzlu cam", "glass", "cam efekti")) {
            val enabled = !isOff()
            prefs.edit { putBoolean(Settings.PREF_GLASS_MODE_ENABLED, enabled) }
            changes += if (enabled) "Buzlu cam modu açıldı" else "Buzlu cam modu kapatıldı"
        }
        if (has("otomatik renk", "auto palette", "otomatik palet")) {
            val enabled = !isOff()
            prefs.edit { putBoolean(Settings.PREF_AUTO_PALETTE_ENABLED, enabled) }
            changes += if (enabled) "Otomatik renk paleti açıldı" else "Otomatik renk paleti kapatıldı"
        }
        if (has("hareketi azalt", "hareket azaltma")) {
            val enabled = !isOff()
            prefs.edit { putBoolean(Settings.PREF_REDUCE_MOTION, enabled) }
            changes += if (enabled) "Hareket azaltma açıldı" else "Hareket azaltma kapatıldı"
        }

        // Key shape
        if (has("tuş şekli", "tuşlar")) {
            when {
                has("kapsül", "kapsul") -> { prefs.edit { putString(Settings.PREF_KEY_SHAPE, "capsule") }; changes += "Tuş şekli: Kapsül" }
                has("altıgen", "altigen") -> { prefs.edit { putString(Settings.PREF_KEY_SHAPE, "hexagon") }; changes += "Tuş şekli: Altıgen" }
                has("kare") -> { prefs.edit { putString(Settings.PREF_KEY_SHAPE, "square") }; changes += "Tuş şekli: Kare" }
                has("yuvarlak") -> { prefs.edit { putString(Settings.PREF_KEY_SHAPE, "rounded") }; changes += "Tuş şekli: Yuvarlak" }
            }
        }

        // Font
        if (has("yazı tipi", "font")) {
            when {
                has("monospace", "mono") -> { prefs.edit { putString(Settings.PREF_FONT_FAMILY, "monospace") }; changes += "Yazı tipi: Monospace" }
                has("serif") -> { prefs.edit { putString(Settings.PREF_FONT_FAMILY, "serif") }; changes += "Yazı tipi: Serif" }
                has("el yazısı", "el yazisi", "cursive") -> { prefs.edit { putString(Settings.PREF_FONT_FAMILY, "cursive") }; changes += "Yazı tipi: El yazısı" }
                has("sistem") -> { prefs.edit { putString(Settings.PREF_FONT_FAMILY, "system") }; changes += "Yazı tipi: Sistem" }
            }
        }

        // Sound / vibration
        if (has("ses")) {
            if (has("paket", "mekanik", "switch", "daktilo", "pop")) {
                when {
                    has("blue") -> { prefs.edit { putString(Settings.PREF_SOUND_PACK, "blue_switch") }; changes += "Ses paketi: Blue Switch" }
                    has("brown") -> { prefs.edit { putString(Settings.PREF_SOUND_PACK, "brown_switch") }; changes += "Ses paketi: Brown Switch" }
                    has("red") -> { prefs.edit { putString(Settings.PREF_SOUND_PACK, "red_switch") }; changes += "Ses paketi: Red Switch" }
                    has("daktilo") -> { prefs.edit { putString(Settings.PREF_SOUND_PACK, "typewriter") }; changes += "Ses paketi: Daktilo" }
                    has("pop") -> { prefs.edit { putString(Settings.PREF_SOUND_PACK, "pop") }; changes += "Ses paketi: Pop" }
                    has("mekanik") -> { prefs.edit { putString(Settings.PREF_SOUND_PACK, "blue_switch") }; changes += "Ses paketi: Blue Switch" }
                }
            } else if (isOff() || isOn()) {
                val enabled = !isOff()
                prefs.edit { putBoolean(Settings.PREF_SOUND_ON, enabled) }
                changes += if (enabled) "Tuş sesi açıldı" else "Tuş sesi kapatıldı"
            }
        }
        if (has("titreşim")) {
            if (has("desen", "pattern", "yumuşak", "çift", "mekanik")) {
                when {
                    has("yumuşak") -> { prefs.edit { putString(Settings.PREF_VIBRATION_PATTERN, "soft") }; changes += "Titreşim deseni: Yumuşak" }
                    has("çift", "double") -> { prefs.edit { putString(Settings.PREF_VIBRATION_PATTERN, "double_tap") }; changes += "Titreşim deseni: Çift tık" }
                    has("mekanik") -> { prefs.edit { putString(Settings.PREF_VIBRATION_PATTERN, "mechanical") }; changes += "Titreşim deseni: Mekanik" }
                }
            } else if (isOff() || isOn()) {
                val enabled = !isOff()
                prefs.edit { putBoolean(Settings.PREF_VIBRATION_ENABLED, enabled) }
                changes += if (enabled) "Titreşim açıldı" else "Titreşim kapatıldı"
            }
        }

        // One handed
        if (has("tek el", "tek elle")) {
            prefs.edit { putBoolean(Settings.PREF_ONE_HANDED_CUSTOM_ENABLED, !isOff()) }
            changes += if (isOff()) "Tek elle kullanım kapatıldı" else "Tek elle kullanım açıldı"
            when {
                has("sağ", "sag") -> { prefs.edit { putString(Settings.PREF_ONE_HANDED_SIDE, "right") }; changes += "Tek el tarafı: Sağ" }
                has("sol") -> { prefs.edit { putString(Settings.PREF_ONE_HANDED_SIDE, "left") }; changes += "Tek el tarafı: Sol" }
            }
        }

        // Suggestion bar / enter
        if (has("öneri çubuğu", "öneri çubugu")) {
            val visible = !isOff()
            prefs.edit { putBoolean(Settings.PREF_SUGGESTION_BAR_VISIBLE, visible) }
            changes += if (visible) "Öneri çubuğu gösterildi" else "Öneri çubuğu gizlendi"
        }
        if (has("enter")) {
            when {
                has("yeni satır", "yeni satir") -> { prefs.edit { putString(Settings.PREF_ENTER_KEY_STYLE, "new_line") }; changes += "Enter stili: Yeni satır" }
                has("metin") -> { prefs.edit { putString(Settings.PREF_ENTER_KEY_STYLE, "text") }; changes += "Enter stili: Metin" }
                has("ok") -> { prefs.edit { putString(Settings.PREF_ENTER_KEY_STYLE, "arrow") }; changes += "Enter stili: Ok" }
            }
        }

        // Numeric adjustments
        val number = Regex("(\\d{1,3})").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (number != null) {
            when {
                has("yükseklik", "yukseklik") -> {
                    val v = number.coerceIn(60, 150)
                    prefs.edit { putInt(Settings.PREF_KEYBOARD_TOTAL_HEIGHT, v) }
                    changes += "Klavye yüksekliği: %$v"
                }
                has("tuş aralığı", "tus araligi") -> {
                    val v = number.coerceIn(0, 300)
                    prefs.edit { putInt(Settings.PREF_KEY_GAP_CUSTOM, v) }
                    changes += "Tuş aralığı: %$v"
                }
                has("satır aralığı", "satir araligi") -> {
                    val v = number.coerceIn(0, 300)
                    prefs.edit { putInt(Settings.PREF_ROW_GAP, v) }
                    changes += "Satır aralığı: %$v"
                }
                has("köşe", "kose") -> {
                    val v = number.coerceIn(0, 40)
                    prefs.edit { putInt(Settings.PREF_KEY_CORNER_RADIUS, v) }
                    changes += "Köşe yuvarlaklığı: $v"
                }
                has("kenarlık", "kenarlik") -> {
                    val v = number.coerceIn(0, 10)
                    prefs.edit { putInt(Settings.PREF_KEY_BORDER_WIDTH, v) }
                    changes += "Kenarlık kalınlığı: $v"
                }
                has("saydamlık") -> {
                    val v = number.coerceIn(0, 100)
                    prefs.edit { putInt(Settings.PREF_KEYBOARD_TRANSPARENCY, v) }
                    changes += "Klavye saydamlığı: %$v"
                }
                has("karartma") -> {
                    val v = number.coerceIn(0, 100)
                    prefs.edit { putInt(Settings.PREF_BACKGROUND_DIM, v) }
                    changes += "Arka plan karartma: %$v"
                }
                has("blur", "bulanıklık", "bulaniklik") -> {
                    val v = number.coerceIn(0, 100)
                    if (has("cam", "glass")) {
                        prefs.edit { putInt(Settings.PREF_GLASS_BLUR, v) }
                        changes += "Cam bulanıklığı: $v"
                    } else {
                        prefs.edit { putInt(Settings.PREF_BACKGROUND_BLUR, v) }
                        changes += "Arka plan bulanıklığı: $v"
                    }
                }
                has("yoğunluk", "yogunluk") -> {
                    val v = number.coerceIn(0, 100)
                    if (has("arka plan")) {
                        prefs.edit { putInt(Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, v) }
                        changes += "Arka plan yoğunluğu: $v"
                    } else {
                        prefs.edit { putInt(Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, v) }
                        changes += "Efekt yoğunluğu: $v"
                    }
                }
                has("hız", "hiz") -> {
                    val v = number.coerceIn(0, 100)
                    when {
                        has("rgb", "gökkuşağı") -> { prefs.edit { putInt(Settings.PREF_KEY_RGB_SPEED, v) }; changes += "RGB hızı: $v" }
                        has("arka plan") -> { prefs.edit { putInt(Settings.PREF_ANIMATED_BACKGROUND_SPEED, v) }; changes += "Arka plan hızı: $v" }
                        else -> { prefs.edit { putInt(Settings.PREF_KEY_PRESS_ANIMATION_SPEED, v) }; changes += "Efekt hızı: $v" }
                    }
                }
                has("kalınlık", "kalinlik") && has("yazı", "font") -> {
                    val v = (number * 100).coerceIn(100, 900)
                    prefs.edit { putInt(Settings.PREF_FONT_WEIGHT, v) }
                    changes += "Yazı kalınlığı: $v"
                }
            }
        }

        // Color theme request
        if (changes.isEmpty() || (has("tema") && has("renk", "kırmızı", "mavi", "yeşil", "mor", "pembe", "turuncu", "sarı", "siyah", "beyaz", "turkuaz", "lacivert"))) {
            val palette = colorPaletteFor(lower)
            if (palette != null) {
                val theme = PresetTheme(
                    id = "custom_${System.currentTimeMillis()}",
                    name = "AI Renk Teması",
                    description = "Doğal dil isteğinden oluşturulan renk teması.",
                    imageUrl = "",
                    previewUrl = "",
                    colors = palette,
                )
                PresetThemeRepository.saveCustomTheme(context, theme)
                PresetThemeRepository.applyTheme(context, theme)
                changes += "Renk teması oluşturuldu ve uygulandı: AI Renk Teması"
            }
        }

        if (changes.isEmpty()) {
            throw IllegalArgumentException(
                "İfade anlaşılamadı. Örnek: \"animasyonları aç\", \"neon efekt\", \"tuş şekli kapsül\", \"klavye yüksekliği 120\", \"mor tema\", \"ses kapat\", \"öneri çubuğunu gizle\"."
            )
        }
        CustomizationManager.refresh(context)
        return changes.joinToString("\n") { "• $it" }
    }

    private fun colorPaletteFor(lower: String): Map<String, String>? {
        val (bg, keys, accent) = when {
            lower.contains("kırmızı") || lower.contains("kirmizi") -> Triple("#2A0D0D", "#5C1A1A", "#FF4D4D")
            lower.contains("mavi") || lower.contains("lacivert") -> Triple("#071428", "#122A4D", "#4D8DFF")
            lower.contains("yeşil") || lower.contains("yesil") || lower.contains("orman") || lower.contains("forest") -> Triple("#0B2115", "#18402A", "#3DD68C")
            lower.contains("mor") || lower.contains("menekşe") -> Triple("#170E2B", "#33205A", "#A56BFF")
            lower.contains("gece") || lower.contains("night") -> Triple("#080D1A", "#19263F", "#77A8FF")
            lower.contains("neon") -> Triple("#10101A", "#23233A", "#39FFB6")
            lower.contains("anime") -> Triple("#211331", "#433062", "#FF77C8")
            lower.contains("pembe") || lower.contains("fuşya") -> Triple("#2A1020", "#541E3E", "#FF5CA8")
            lower.contains("turuncu") -> Triple("#2A1508", "#542A12", "#FF8C1A")
            lower.contains("sarı") || lower.contains("sari") -> Triple("#2A2308", "#4F4214", "#FFD93D")
            lower.contains("turkuaz") || lower.contains("cam göbeği") -> Triple("#072226", "#0F4048", "#2DD4BF")
            lower.contains("siyah") || lower.contains("koyu") -> Triple("#08090C", "#1B1D24", "#9CA3AF")
            lower.contains("beyaz") || lower.contains("açık") || lower.contains("acik") -> Triple("#E8ECF4", "#C9D1E0", "#4D6BFF")
            else -> return null
        }
        return PresetThemeRepository.buildPalette(bg, keys, "#F5F7FC", accent)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.customization

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.ai.AiAssistantClient
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Natural-language configuration agent.
 * - Generates a complete keyboard theme JSON via the configured AI model and saves/applies it.
 * - Applies common settings changes described in Turkish natural language (works offline too).
 */
object AiConfigAgent {
    private const val THEME_SYSTEM_PROMPT =
        "Sen bir Android klavye tema tasarımcısısın. Kullanıcının isteğine göre bir klavye teması üret. " +
            "SADECE geçerli bir JSON nesnesi döndür; açıklama, markdown veya kod bloğu ekleme. " +
            "JSON şu alanları içermeli: name, description, colors. colors içinde şu anahtarlar olmalı: " +
            "background, keys, functional_keys, spacebar, text, hint_text, accent, suggestion_text, spacebar_text, gesture. " +
            "Tüm renkler #RRGGBB biçiminde olmalı ve okunabilir kontrast sağlamalı."

    suspend fun generateAndApplyTheme(context: Context, prompt: String): PresetTheme {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Lütfen tema isteğinizi yazın.")
        val result = withContext(Dispatchers.IO) {
            AiAssistantClient.run(context, THEME_SYSTEM_PROMPT, trimmed)
        }
        if (!result.ok) throw IllegalStateException(result.error ?: "Yapay zeka isteği başarısız.")
        val jsonText = extractJsonObject(result.text)
            ?: throw IllegalStateException("Yapay zeka geçerli bir tema JSON'u döndürmedi.")
        val parsed = PresetThemeRepository.parseThemeJson(jsonText)
        val colors = ensureFullPalette(parsed)
        val theme = PresetTheme(
            id = "custom_${System.currentTimeMillis()}",
            name = parsed.name.ifBlank { "AI Teması" },
            description = parsed.description.ifBlank { "Yapay zeka ile oluşturulan özel tema." },
            imageUrl = "",
            previewUrl = "",
            colors = colors,
        )
        PresetThemeRepository.saveCustomTheme(context, theme)
        PresetThemeRepository.applyTheme(context, theme)
        return theme
    }

    private fun ensureFullPalette(theme: PresetTheme): Map<String, String> {
        val c = theme.colors
        val required = listOf("background", "keys", "text", "accent")
        if (required.all { c[it]?.let { v -> PresetThemeRepository.isValidHexColor(v) } == true } && c.size >= 6) {
            return c
        }
        return PresetThemeRepository.buildPalette(
            c["background"] ?: "#101322",
            c["keys"] ?: "#252C5A",
            c["text"] ?: "#F5F7FC",
            c["accent"] ?: "#8A6BFF",
        )
    }

    private fun extractJsonObject(raw: String): String? {
        var text = raw.trim()
        text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
        if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }

    /**
     * Parses Turkish natural-language instructions and applies matching preferences.
     * Returns a Turkish summary of the applied changes.
     */
    suspend fun applyNaturalLanguage(context: Context, instruction: String): String {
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
        return changes.joinToString("\n") { "• $it" }
    }

    private fun colorPaletteFor(lower: String): Map<String, String>? {
        val (bg, keys, accent) = when {
            lower.contains("kırmızı") || lower.contains("kirmizi") -> Triple("#2A0D0D", "#5C1A1A", "#FF4D4D")
            lower.contains("mavi") || lower.contains("lacivert") -> Triple("#071428", "#122A4D", "#4D8DFF")
            lower.contains("yeşil") || lower.contains("yesil") -> Triple("#0B2115", "#18402A", "#3DD68C")
            lower.contains("mor") || lower.contains("menekşe") -> Triple("#170E2B", "#33205A", "#A56BFF")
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

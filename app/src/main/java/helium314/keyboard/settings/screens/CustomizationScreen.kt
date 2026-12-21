package helium314.keyboard.settings.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiAssistantClient
import helium314.keyboard.latin.ai.MacroPaletteActivity
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.AnimatedBackgroundType
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.GestureAction
import helium314.keyboard.latin.utils.customization.KeyAnimationStyle
import helium314.keyboard.latin.utils.customization.PerAppProfile
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun CustomizationScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = "Özelleştirme ve Gelişmiş Ayarlar",
        settings = emptyList<Any?>(),
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                // ------------------------------------------------ Animations / background
                SectionHeader(
                    "Klavye Animasyonları",
                    "Arka plan ve tuş basış animasyonlarını tek anahtarla açıp kapatın. Varsayılan olarak kapalıdır ve pil dostudur."
                )
                TogglePref(
                    "Animasyonları etkinleştir",
                    "Hareketli arka plan ve tuş efektleri için genel ana anahtar.",
                    Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED,
                    Defaults.PREF_KEYBOARD_ANIMATIONS_ENABLED
                )
                ChoicePref(
                    "Tuş basış efekti",
                    Settings.PREF_KEY_PRESS_ANIMATION_STYLE,
                    Defaults.PREF_KEY_PRESS_ANIMATION_STYLE,
                    listOf(
                        "Kapalı" to KeyAnimationStyle.NONE,
                        "Dalga (ripple)" to KeyAnimationStyle.RIPPLE,
                        "Neon parlama" to KeyAnimationStyle.NEON_GLOW,
                        "Zıplama" to KeyAnimationStyle.SCALE_BOUNCE,
                        "Solma dalgası" to KeyAnimationStyle.FADE_WAVE,
                        "Çoklu dalga" to KeyAnimationStyle.WAVE,
                        "Parçacık patlaması" to KeyAnimationStyle.PARTICLE_BURST,
                        "3B basma derinliği" to KeyAnimationStyle.DEPTH_3D
                    )
                )
                IntField("Efekt yoğunluğu (0-100)", Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, Defaults.PREF_KEY_PRESS_ANIMATION_INTENSITY)
                IntField("Efekt hızı (0-100)", Settings.PREF_KEY_PRESS_ANIMATION_SPEED, Defaults.PREF_KEY_PRESS_ANIMATION_SPEED)

                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Hareketli Arka Plan",
                    "Gradyan akışı, yıldız/parçacık veya GIF tabanlı hareketli arka plan seçin; hız ve yoğunluk ayarlarını yapın."
                )
                TogglePref(
                    "Hareketli arka planı etkinleştir",
                    "Klavye arkasında animasyonlu bir katman gösterir.",
                    Settings.PREF_ANIMATED_BACKGROUND_ENABLED,
                    Defaults.PREF_ANIMATED_BACKGROUND_ENABLED
                )
                ChoicePref(
                    "Hareketli arka plan türü",
                    Settings.PREF_ANIMATED_BACKGROUND_TYPE,
                    Defaults.PREF_ANIMATED_BACKGROUND_TYPE,
                    listOf(
                        "Gradyan akışı" to AnimatedBackgroundType.GRADIENT,
                        "Parçacık" to AnimatedBackgroundType.PARTICLES,
                        "Yıldızlar" to AnimatedBackgroundType.STARS,
                        "GIF" to AnimatedBackgroundType.GIF,
                        "Döngü" to AnimatedBackgroundType.IMAGE_LOOP,
                        "Kapalı" to AnimatedBackgroundType.NONE
                    )
                )
                IntField("Arka plan hızı (0-100)", Settings.PREF_ANIMATED_BACKGROUND_SPEED, Defaults.PREF_ANIMATED_BACKGROUND_SPEED)
                IntField("Arka plan yoğunluğu (0-100)", Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, Defaults.PREF_ANIMATED_BACKGROUND_INTENSITY)
                TextPref(
                    "GIF / arka plan dosya yolu",
                    "GIF türü için cihazdaki .gif dosyasının tam yolunu yazın; bulunamazsa güvenli olarak gradyan gösterilir.",
                    Settings.PREF_ANIMATED_BACKGROUND_URI,
                    Defaults.PREF_ANIMATED_BACKGROUND_URI
                )
                TogglePref(
                    "Pil tasarrufunda hareketi azalt",
                    "Güç tasarrufu açıkken animasyonları otomatik olarak duraklatır.",
                    Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER,
                    Defaults.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER
                )
                TogglePref(
                    "Arka plan resminden otomatik renk paleti",
                    "Dynamic/Auto Palette: arka plan görselinin baskın renklerini klavye paletine dönüştürmeyi dener; başarısız olursa mevcut renkler korunur.",
                    Settings.PREF_AUTO_PALETTE_ENABLED,
                    Defaults.PREF_AUTO_PALETTE_ENABLED
                )

                // ------------------------------------------------ Key shape / RGB / touch
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Tuş Görünümü, Renkler ve Dokunma Efektleri",
                    "Tuş şekli, gökkuşağı/RGB renk modu ve basışta parçacık, dalga, neon, 3B derinlik gibi efektleri özelleştirin."
                )
                ChoicePref(
                    "Tuş şekli",
                    Settings.PREF_KEY_SHAPE,
                    Defaults.PREF_KEY_SHAPE,
                    listOf(
                        "Kare" to "square",
                        "Yuvarlak" to "rounded",
                        "Kapsül" to "capsule",
                        "Altıgen" to "hexagon"
                    )
                )
                TogglePref(
                    "Tuş başına RGB / gökkuşağı gradyan modu",
                    "Klavye üzerinde hareketli gökkuşağı renk tonları uygular.",
                    Settings.PREF_KEY_RGB_ENABLED,
                    Defaults.PREF_KEY_RGB_ENABLED
                )
                IntField("RGB renk hızı (0-100)", Settings.PREF_KEY_RGB_SPEED, Defaults.PREF_KEY_RGB_SPEED)

                // ------------------------------------------------ Glass / transparency
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Buzlu Cam / Glassmorphism",
                    "Yarı saydam ve bulanık klavye görünümü için cam efektini ve saydamlık oranlarını ayarlayın."
                )
                TogglePref(
                    "Buzlu cam (glassmorphism) modu",
                    "Klavyeye blur ve saydamlık hissi veren cam efektini etkinleştirir.",
                    Settings.PREF_GLASS_MODE_ENABLED,
                    Defaults.PREF_GLASS_MODE_ENABLED
                )
                IntField("Cam bulanıklığı (0-100)", Settings.PREF_GLASS_BLUR, Defaults.PREF_GLASS_BLUR)
                IntField("Cam saydamlığı (0-100)", Settings.PREF_GLASS_ALPHA, Defaults.PREF_GLASS_ALPHA)
                IntField("Klavye saydamlığı (0-100)", Settings.PREF_KEYBOARD_TRANSPARENCY, Defaults.PREF_KEYBOARD_TRANSPARENCY)
                IntField("Arka plan karartma (0-100)", Settings.PREF_BACKGROUND_DIM, Defaults.PREF_BACKGROUND_DIM)
                IntField("Arka plan bulanıklığı (0-100)", Settings.PREF_BACKGROUND_BLUR, Defaults.PREF_BACKGROUND_BLUR)

                // ------------------------------------------------ Key preview popup
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Tuş Basış Balonu (Harf Önizleme)",
                    "Tuşa basıldığında büyütülmüş harf balonunu göster veya gizle; boyut ve stilini seç."
                )
                TogglePref(
                    "Harf balonunu göster",
                    "Kapalıyken tuş basışında büyütülmüş önizleme balonu gösterilmez.",
                    Settings.PREF_KEY_PREVIEW_ENABLED,
                    Defaults.PREF_KEY_PREVIEW_ENABLED
                )
                ChoicePref(
                    "Balon boyutu",
                    Settings.PREF_KEY_PREVIEW_SIZE,
                    Defaults.PREF_KEY_PREVIEW_SIZE,
                    listOf("Küçük" to "small", "Normal" to "normal", "Büyük" to "large")
                )
                ChoicePref(
                    "Balon stili",
                    Settings.PREF_KEY_PREVIEW_STYLE,
                    Defaults.PREF_KEY_PREVIEW_STYLE,
                    listOf("Yuvarlak" to "rounded", "Kare" to "square", "Konuşma balonu" to "bubble")
                )

                // ------------------------------------------------ Sound / vibration
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Mekanik Klavye Ses ve Titreşim Paketleri",
                    "Blue/Brown/Red switch, pop ve daktilo sesleri ile çift tık, yumuşak ve mekanik titreşim desenleri."
                )
                ChoicePref(
                    "Mekanik ses paketi",
                    Settings.PREF_SOUND_PACK,
                    Defaults.PREF_SOUND_PACK,
                    listOf(
                        "Varsayılan" to "default",
                        "Blue Switch" to "blue_switch",
                        "Brown Switch" to "brown_switch",
                        "Red Switch" to "red_switch",
                        "Pop" to "pop",
                        "Daktilo" to "typewriter"
                    )
                )
                IntField("Ses paketi seviyesi (0-100)", Settings.PREF_SOUND_PACK_VOLUME, Defaults.PREF_SOUND_PACK_VOLUME)
                ChoicePref(
                    "Titreşim deseni",
                    Settings.PREF_VIBRATION_PATTERN,
                    Defaults.PREF_VIBRATION_PATTERN,
                    listOf(
                        "Varsayılan" to "default",
                        "Yumuşak" to "soft",
                        "Çift tık" to "double_tap",
                        "Mekanik" to "mechanical"
                    )
                )

                // ------------------------------------------------ Font
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Yazı Tipi Ayarları",
                    "Klavye harfleri için sistem, monospace, serif veya el yazısı stilini ve kalınlığı seçin."
                )
                ChoicePref(
                    "Yazı tipi ailesi",
                    Settings.PREF_FONT_FAMILY,
                    Defaults.PREF_FONT_FAMILY,
                    listOf(
                        "Sistem" to "system",
                        "Monospace" to "monospace",
                        "Serif" to "serif",
                        "El yazısı" to "cursive"
                    )
                )
                IntField("Yazı kalınlığı (100-900)", Settings.PREF_FONT_WEIGHT, Defaults.PREF_FONT_WEIGHT, 100..900)

                // ------------------------------------------------ Sizing
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Boyut ve Aralık İnce Ayarı",
                    "Klavyenin toplam yüksekliğini, tuş aralıklarını ve satır aralıklarını yüzde olarak ince ayarlayın."
                )
                IntField("Toplam klavye yüksekliği (%)", Settings.PREF_KEYBOARD_TOTAL_HEIGHT, Defaults.PREF_KEYBOARD_TOTAL_HEIGHT, 60..150)
                IntField("Tuş aralığı (%)", Settings.PREF_KEY_GAP_CUSTOM, Defaults.PREF_KEY_GAP_CUSTOM, 0..300)
                IntField("Satır aralığı (%)", Settings.PREF_ROW_GAP, Defaults.PREF_ROW_GAP, 0..300)

                // ------------------------------------------------ One handed
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Tek Elle Kullanım",
                    "Klavyeyi sol veya sağ ele göre hizala; eğim ve ölçek değerlerini ayarla."
                )
                TogglePref(
                    "Tek elle kullanım modunu etkinleştir",
                    "Klavyeyi seçilen tarafa doğru daraltır ve hizalar.",
                    Settings.PREF_ONE_HANDED_CUSTOM_ENABLED,
                    Defaults.PREF_ONE_HANDED_CUSTOM_ENABLED
                )
                ChoicePref(
                    "Tek el tarafı",
                    Settings.PREF_ONE_HANDED_SIDE,
                    Defaults.PREF_ONE_HANDED_SIDE,
                    listOf("Sol" to "left", "Sağ" to "right")
                )
                IntField("Tek el eğimi (0-25 derece)", Settings.PREF_ONE_HANDED_TILT, Defaults.PREF_ONE_HANDED_TILT, 0..25)
                IntField("Tek el ölçeği (50-100 %)", Settings.PREF_ONE_HANDED_SCALE_CUSTOM, Defaults.PREF_ONE_HANDED_SCALE_CUSTOM, 50..100)

                // ------------------------------------------------ Quick strip
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Üstte Kaydırılabilir Kısayol / Hızlı Yapıştırma Şeridi",
                    "Klavyenin üstünde sık kullanılan metinleri tek dokunuşla yapıştırmak için kaydırılabilir bir şerit gösterir."
                )
                TogglePref(
                    "Hızlı kısayol şeridini göster",
                    "Favori metin ve hızlı yapıştırma öğelerini klavye üstünde gösterir.",
                    Settings.PREF_QUICK_STRIP_ENABLED,
                    Defaults.PREF_QUICK_STRIP_ENABLED
                )
                TextPref(
                    "Kısayol öğeleri (| ile ayırın)",
                    "Örnek: Merhaba|Nasılsın?|Teşekkürler. Öğeler şeritte yatay kaydırılabilir.",
                    Settings.PREF_QUICK_STRIP_ITEMS,
                    Defaults.PREF_QUICK_STRIP_ITEMS
                )
                IntField("Şerit yüksekliği (%)", Settings.PREF_QUICK_STRIP_HEIGHT, Defaults.PREF_QUICK_STRIP_HEIGHT, 60..180)

                // ------------------------------------------------ Enter / suggestion bar
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    "Enter Tuşu ve Öneri Çubuğu",
                    "Enter tuşunda ok, metin veya yeni satır stilini seçin; öneri çubuğunu gösterin/gizleyin ve yüksekliğini ayarlayın."
                )
                ChoicePref(
                    "Enter tuşu stili",
                    Settings.PREF_ENTER_KEY_STYLE,
                    Defaults.PREF_ENTER_KEY_STYLE,
                    listOf("Ok" to "arrow", "Metin" to "text", "Yeni satır" to "new_line")
                )
                TogglePref(
                    "Öneri çubuğunu göster",
                    "Kelime önerilerinin gösterildiği çubuğu açıp kapatır.",
                    Settings.PREF_SUGGESTION_BAR_VISIBLE,
                    Defaults.PREF_SUGGESTION_BAR_VISIBLE
                )
                IntField("Öneri çubuğu yüksekliği (%)", Settings.PREF_SUGGESTION_BAR_HEIGHT, Defaults.PREF_SUGGESTION_BAR_HEIGHT, 60..160)

                // ------------------------------------------------ Existing per-app profiles
                Spacer(Modifier.height(16.dp))
                SectionHeader(
                    "Uygulama Bazlı Profiller",
                    "Ön plandaki uygulamaya göre tema, animasyon ve araç çubuğu ayarlarını otomatik uygulayın."
                )
                TogglePref(
                    stringResource(R.string.per_app_profiles_title),
                    stringResource(R.string.per_app_profiles_summary),
                    Settings.PREF_PER_APP_PROFILES_ENABLED,
                    Defaults.PREF_PER_APP_PROFILES_ENABLED
                )
                PerAppProfilesEditor()

                // ------------------------------------------------ Existing gestures
                Spacer(Modifier.height(16.dp))
                SectionHeader(
                    "Özel Kenar Hareketleri",
                    "Klavye kenarlarından yapılan kaydırmalara imleç, seçim, geri al, pano veya yapay zeka gibi eylemler atayın."
                )
                TogglePref(
                    stringResource(R.string.custom_gestures_title),
                    stringResource(R.string.custom_gestures_summary),
                    Settings.PREF_CUSTOM_GESTURES_ENABLED,
                    Defaults.PREF_CUSTOM_GESTURES_ENABLED
                )
                GestureChoicePref("Sol kenar kaydırma eylemi", Settings.PREF_GESTURE_ACTION_BORDER_LEFT, Defaults.PREF_GESTURE_ACTION_BORDER_LEFT)
                GestureChoicePref("Sağ kenar kaydırma eylemi", Settings.PREF_GESTURE_ACTION_BORDER_RIGHT, Defaults.PREF_GESTURE_ACTION_BORDER_RIGHT)
                GestureChoicePref("Üst kenar kaydırma eylemi", Settings.PREF_GESTURE_ACTION_BORDER_TOP, Defaults.PREF_GESTURE_ACTION_BORDER_TOP)
                GestureChoicePref("Alt kenar kaydırma eylemi", Settings.PREF_GESTURE_ACTION_BORDER_BOTTOM, Defaults.PREF_GESTURE_ACTION_BORDER_BOTTOM)

                // ------------------------------------------------ Existing macros
                Spacer(Modifier.height(16.dp))
                SectionHeader(
                    "Makrolar ve Kısayollar",
                    "Tarih/saat değişkenleri, pano metni ve çok adımlı hızlı eylem şablonları oluşturup çalıştırın."
                )
                Button(onClick = { ctx.startActivity(Intent(ctx, MacroPaletteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                    Text("Makro paletini aç")
                }

                // ------------------------------------------------ Existing AI
                Spacer(Modifier.height(16.dp))
                SectionHeader(
                    "Yapay Zeka Asistanı",
                    "OpenAI uyumlu özel API adresi, model ve güvenli saklanan API anahtarıyla hızlı yazma araçları."
                )
                TogglePref(
                    stringResource(R.string.ai_enabled),
                    stringResource(R.string.ai_enabled_summary),
                    Settings.PREF_AI_ENABLED,
                    Defaults.PREF_AI_ENABLED
                )
                AiSettingsEditor()
            }
        }
    )
}

@Composable
private fun SectionHeader(title: String, description: String) {
    HorizontalDivider(Modifier.padding(bottom = 10.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text(
        description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
    )
}

@Composable
private fun TogglePref(title: String, description: String, key: String, default: Boolean) {
    SwitchPreference(
        name = title,
        key = key,
        default = default,
        description = description
    )
}

@Composable
private fun ChoicePref(label: String, key: String, def: String, options: List<Pair<String, String>>) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var value by rememberSaveable(key) { mutableStateOf(prefs.getString(key, def) ?: def) }
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
    )
    options.chunked(2).forEach { rowOptions ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rowOptions.forEach { (optionLabel, optionValue) ->
                val selected = value == optionValue
                val onClick = {
                    value = optionValue
                    prefs.edit { putString(key, optionValue) }
                }
                if (selected) {
                    Button(onClick = onClick, modifier = Modifier.weight(1f)) { Text(optionLabel) }
                } else {
                    OutlinedButton(onClick = onClick, modifier = Modifier.weight(1f)) { Text(optionLabel) }
                }
            }
            if (rowOptions.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun IntField(
    label: String,
    key: String,
    def: Int,
    range: IntRange = 0..100
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var value by rememberSaveable(key) { mutableStateOf(prefs.getInt(key, def).toString()) }
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val digits = raw.filter { c -> c.isDigit() }.take(4)
            value = digits
            digits.toIntOrNull()?.let { v ->
                val safe = v.coerceIn(range.first, range.last)
                prefs.edit { putInt(key, safe) }
            }
        },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        singleLine = true
    )
}

@Composable
private fun TextPref(label: String, description: String, key: String, def: String) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var value by rememberSaveable(key) { mutableStateOf(prefs.getString(key, def) ?: def) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            prefs.edit { putString(key, it) }
        },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
    )
    Text(
        description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun GestureChoicePref(label: String, key: String, def: String) {
    ChoicePref(
        label,
        key,
        def,
        GestureAction.ALL.map { action -> actionLabel(action) to action }
    )
}

private fun actionLabel(action: String): String = when (action) {
    GestureAction.NONE -> "Yok"
    GestureAction.CURSOR_LEFT -> "İmleç sola"
    GestureAction.CURSOR_RIGHT -> "İmleç sağa"
    GestureAction.CURSOR_UP -> "İmleç yukarı"
    GestureAction.CURSOR_DOWN -> "İmleç aşağı"
    GestureAction.SELECT_ALL -> "Tümünü seç"
    GestureAction.UNDO -> "Geri al"
    GestureAction.REDO -> "Yinele"
    GestureAction.OPEN_CLIPBOARD -> "Panoyu aç"
    GestureAction.OPEN_AI -> "Yapay zekayı aç"
    GestureAction.DELETE_WORD -> "Kelime sil"
    GestureAction.HOME -> "Satır başı"
    GestureAction.END -> "Satır sonu"
    else -> action
}

@Composable
private fun PerAppProfilesEditor() {
    val ctx = LocalContext.current
    var packageName by rememberSaveable { mutableStateOf(CustomizationManager.getActivePackage().orEmpty()) }
    var themeColors by rememberSaveable { mutableStateOf("") }
    var toolbarKeys by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val active = CustomizationManager.getActivePackage() ?: "bilinmiyor"
    Text("Aktif uygulama: $active", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(
        value = packageName,
        onValueChange = { packageName = it },
        label = { Text("Paket adı (örn. com.whatsapp)") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    OutlinedTextField(
        value = themeColors,
        onValueChange = { themeColors = it },
        label = { Text("Tema renk adı (isteğe bağlı)") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    OutlinedTextField(
        value = toolbarKeys,
        onValueChange = { toolbarKeys = it },
        label = { Text("Araç çubuğu tuşları (isteğe bağlı)") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    Row(Modifier.padding(top = 4.dp)) {
        Button(onClick = {
            val pkg = packageName.trim()
            if (pkg.isBlank()) {
                status = "Paket adı gerekli"
                return@Button
            }
            val profile = PerAppProfile(
                packageName = pkg,
                enabled = true,
                themeColors = themeColors.trim().ifBlank { null },
                themeColorsNight = themeColors.trim().ifBlank { null },
                toolbarKeysPref = toolbarKeys.trim().ifBlank { null },
                keyAnimationStyle = ctx.prefs().getString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE),
                animatedBackgroundType = ctx.prefs().getString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE),
            )
            CustomizationManager.upsertProfile(ctx, profile)
            status = "Profil kaydedildi: $pkg"
        }) { Text("Profili kaydet") }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = {
            val pkg = packageName.trim()
            if (pkg.isNotBlank()) {
                CustomizationManager.removeProfile(ctx, pkg)
                status = "Profil kaldırıldı: $pkg"
            }
        }) { Text("Kaldır") }
    }
    val profiles = CustomizationManager.getProfiles(ctx)
    if (profiles.isNotEmpty()) {
        Text(
            "Kayıtlı profiller: ${profiles.joinToString { it.packageName }}",
            style = MaterialTheme.typography.bodySmall
        )
    }
    if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun AiSettingsEditor() {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var apiUrl by rememberSaveable { mutableStateOf(prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL) ?: Defaults.PREF_AI_API_URL) }
    var model by rememberSaveable { mutableStateOf(prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL) ?: Defaults.PREF_AI_MODEL) }
    var systemPrompt by rememberSaveable { mutableStateOf(prefs.getString(Settings.PREF_AI_SYSTEM_PROMPT, Defaults.PREF_AI_SYSTEM_PROMPT) ?: Defaults.PREF_AI_SYSTEM_PROMPT) }
    var apiKey by rememberSaveable { mutableStateOf(SecureKeyStore.getApiKey(ctx).orEmpty()) }
    var maxTokens by rememberSaveable { mutableStateOf(prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS).toString()) }
    var temp by rememberSaveable { mutableStateOf(prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE).toString()) }
    OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text("OpenAI uyumlu API adresi (HTTPS)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API anahtarı (güvenli depoda saklanır)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model adı") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = systemPrompt, onValueChange = { systemPrompt = it }, label = { Text("Sistem istemi") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
    Row {
        OutlinedTextField(value = temp, onValueChange = { temp = it }, label = { Text("Sıcaklık") }, modifier = Modifier.weight(1f), singleLine = true)
        Spacer(Modifier.padding(4.dp))
        OutlinedTextField(value = maxTokens, onValueChange = { maxTokens = it }, label = { Text("Maks. token") }, modifier = Modifier.weight(1f), singleLine = true)
    }
    Row(Modifier.padding(top = 4.dp)) {
        Button(onClick = {
            if (!AiAssistantClient.isHttpsUrl(apiUrl)) {
                Toast.makeText(ctx, "API adresi HTTPS ile başlamalı.", Toast.LENGTH_SHORT).show()
                return@Button
            }
            prefs.edit()
                .putString(Settings.PREF_AI_API_URL, apiUrl.trim())
                .putString(Settings.PREF_AI_MODEL, model.trim())
                .putString(Settings.PREF_AI_SYSTEM_PROMPT, systemPrompt)
                .putFloat(Settings.PREF_AI_TEMPERATURE, temp.toFloatOrNull() ?: Defaults.PREF_AI_TEMPERATURE)
                .putInt(Settings.PREF_AI_MAX_TOKENS, maxTokens.toIntOrNull()?.coerceAtLeast(1) ?: Defaults.PREF_AI_MAX_TOKENS)
                .apply()
            SecureKeyStore.setApiKey(ctx, apiKey.trim())
            Toast.makeText(ctx, "Yapay zeka ayarları kaydedildi.", Toast.LENGTH_SHORT).show()
        }) { Text("Yapay zeka ayarlarını kaydet") }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = {
            SecureKeyStore.clearApiKey(ctx)
            apiKey = ""
            Toast.makeText(ctx, "API anahtarı temizlendi.", Toast.LENGTH_SHORT).show()
        }) { Text("Anahtarı temizle") }
    }
}

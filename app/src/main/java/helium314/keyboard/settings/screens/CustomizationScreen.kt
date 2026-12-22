package helium314.keyboard.settings.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiAssistantClient
import helium314.keyboard.latin.ai.AiRequestHistory
import helium314.keyboard.latin.ai.MacroPaletteActivity
import helium314.keyboard.latin.ai.LiveTranslationManager
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.AiConfigAgent
import helium314.keyboard.latin.utils.customization.AppliedThemeSnapshot
import helium314.keyboard.latin.utils.customization.AnimatedBackgroundType
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.GestureAction
import helium314.keyboard.latin.utils.customization.KeyAnimationStyle
import helium314.keyboard.latin.utils.customization.PerAppProfile
import helium314.keyboard.latin.utils.customization.PresetTheme
import helium314.keyboard.latin.utils.customization.PresetThemeRepository
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.preferences.SwitchPreference
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException

@Composable
fun CustomizationScreen(
    onClickBack: () -> Unit,
    onClickPresetThemes: () -> Unit = {},
) {
    val ctx = LocalContext.current
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.customization_screen_title),
        settings = emptyList<Any?>(),
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {

                // ================================================= 1. Görünüm ve Temalar
                CollapsibleSection(
                    key = "appearance",
                    title = "Görünüm ve Temalar",
                    description = "Hazır temalar, yapay zeka ile tema oluşturma, arka plan ve animasyonlu arka plan, buzlu cam/saydamlık, otomatik renk paleti ve yazı tipi ayarları.",
                    defaultExpanded = true
                ) {
                    Button(onClick = onClickPresetThemes, modifier = Modifier.fillMaxWidth()) {
                        Text("Hazır Temaları Aç")
                    }
                    Spacer(Modifier.height(8.dp))
                    AiThemeCreatorBox(ctx, "AI ile Tema Oluştur")
                    Spacer(Modifier.height(10.dp))

                    SubHeader("Hareketli Arka Plan")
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
                        "Arka plan resminden otomatik renk paleti",
                        "Arka plan görselinin baskın renklerini klavye paletine dönüştürmeyi dener; başarısız olursa mevcut renkler korunur.",
                        Settings.PREF_AUTO_PALETTE_ENABLED,
                        Defaults.PREF_AUTO_PALETTE_ENABLED
                    )

                    SubHeader("Buzlu Cam / Saydamlık")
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

                    SubHeader("Yazı Tipi")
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
                }

                // ================================================= 2. Tuşlar ve Düzen
                CollapsibleSection(
                    key = "keys_layout",
                    title = "Tuşlar ve Düzen",
                    description = "Tuş şekli, köşe yuvarlaklığı, kenarlık, saydamlık, RGB, harf balonu, klavye yüksekliği, aralıklar, tek elle kullanım, kısayol şeridi ve Enter tuşu.",
                    defaultExpanded = false
                ) {
                    SubHeader("Tuş Görünümü")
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
                    IntField("Köşe yuvarlaklığı (0-40)", Settings.PREF_KEY_CORNER_RADIUS, Defaults.PREF_KEY_CORNER_RADIUS, 0..40)
                    TogglePref(
                        "Tuş kenarlıklarını göster",
                        "Tuşlar arasında ince kenarlık çizer.",
                        Settings.PREF_THEME_KEY_BORDERS,
                        Defaults.PREF_THEME_KEY_BORDERS
                    )
                    IntField("Kenarlık kalınlığı (0-10)", Settings.PREF_KEY_BORDER_WIDTH, Defaults.PREF_KEY_BORDER_WIDTH, 0..10)
                    IntField("Tuş saydamlığı (0-100)", Settings.PREF_KEY_TRANSPARENCY, Defaults.PREF_KEY_TRANSPARENCY)
                    TogglePref(
                        "Tuş başına RGB / gökkuşağı gradyan modu",
                        "Klavye üzerinde hareketli gökkuşağı renk tonları uygular.",
                        Settings.PREF_KEY_RGB_ENABLED,
                        Defaults.PREF_KEY_RGB_ENABLED
                    )
                    IntField("RGB renk hızı (0-100)", Settings.PREF_KEY_RGB_SPEED, Defaults.PREF_KEY_RGB_SPEED)

                    SubHeader("Harf Balonu (Tuş Basış Önizleme)")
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

                    SubHeader("Boyut ve Aralık")
                    IntField("Toplam klavye yüksekliği (%)", Settings.PREF_KEYBOARD_TOTAL_HEIGHT, Defaults.PREF_KEYBOARD_TOTAL_HEIGHT, 60..150)
                    IntField("Tuş aralığı (%)", Settings.PREF_KEY_GAP_CUSTOM, Defaults.PREF_KEY_GAP_CUSTOM, 0..300)
                    IntField("Satır aralığı (%)", Settings.PREF_ROW_GAP, Defaults.PREF_ROW_GAP, 0..300)

                    SubHeader("Tek Elle Kullanım")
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

                    SubHeader("Favori / Hızlı Kısayol Şeridi ve Araç Çubuğu")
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
                    OutlinedButton(
                        onClick = { SettingsDestination.navigateTo(SettingsDestination.Toolbar) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Klavye Araç Çubuğu Ayarlarını Aç")
                    }

                    SubHeader("Enter Tuşu ve Öneri Çubuğu")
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
                }

                // ================================================= 3. Animasyon ve Efektler
                CollapsibleSection(
                    key = "animations",
                    title = "Animasyon ve Efektler",
                    description = "Tuş basış animasyonları, dalga/neon/parçacık/3B efektler, hız ve yoğunluk, animasyon eğrisi ve hareket azaltma.",
                    defaultExpanded = false
                ) {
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
                    ChoicePref(
                        "Animasyon eğrisi",
                        Settings.PREF_ANIMATION_CURVE,
                        Defaults.PREF_ANIMATION_CURVE,
                        listOf(
                            "Doğrusal" to "linear",
                            "Yavaş başla" to "ease_in",
                            "Yavaş bitir" to "ease_out",
                            "Yumuşak" to "ease_in_out",
                            "Yaylanma" to "spring"
                        )
                    )
                    TogglePref(
                        "Hareketi azalt",
                        "Sistemdeki hareket azaltma tercihine ek olarak tüm klavye animasyonlarını yumuşatır.",
                        Settings.PREF_REDUCE_MOTION,
                        Defaults.PREF_REDUCE_MOTION
                    )
                    TogglePref(
                        "Pil tasarrufunda hareketi azalt",
                        "Güç tasarrufu açıkken animasyonları otomatik olarak duraklatır.",
                        Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER,
                        Defaults.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER
                    )
                }

                // ================================================= 4. Ses ve Titreşim
                CollapsibleSection(
                    key = "sound_haptics",
                    title = "Ses ve Titreşim",
                    description = "Tuş sesi ve titreşimi açıp kapatma, mekanik ses paketleri ve titreşim desenleri.",
                    defaultExpanded = false
                ) {
                    TogglePref(
                        "Tuş sesi",
                        "Klavyeye basıldığında ses çalar.",
                        Settings.PREF_SOUND_ON,
                        Defaults.PREF_SOUND_ON
                    )
                    TogglePref(
                        "Titreşim",
                        "Klavyeye basıldığında dokunsal geri bildirim verir.",
                        Settings.PREF_VIBRATION_ENABLED,
                        Defaults.PREF_VIBRATION_ENABLED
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
                }

                // ================================================= 5. Hareketler, Makrolar ve Profiller
                CollapsibleSection(
                    key = "gestures_macros_profiles",
                    title = "Hareketler, Makrolar ve Profiller",
                    description = "Özel kenar hareketleri, uygulama bazlı profiller ve tarih/saat/pano destekli makrolar.",
                    defaultExpanded = false
                ) {
                    SubHeader("Özel Kenar Hareketleri")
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

                    SubHeader("Uygulama Bazlı Profiller")
                    TogglePref(
                        stringResource(R.string.per_app_profiles_title),
                        stringResource(R.string.per_app_profiles_summary),
                        Settings.PREF_PER_APP_PROFILES_ENABLED,
                        Defaults.PREF_PER_APP_PROFILES_ENABLED
                    )
                    PerAppProfilesEditor()

                    SubHeader("Makrolar ve Kısayollar")
                    Text(
                        "Tarih/saat değişkenleri, pano metni ve çok adımlı hızlı eylem şablonları oluşturup çalıştırın.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            ctx.startActivity(
                                Intent(ctx, MacroPaletteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Makro paletini aç")
                    }
                }

                // ================================================= 6. Yapay Zeka
                CollapsibleSection(
                    key = "ai",
                    title = "Yapay Zeka",
                    description = "OpenAI uyumlu API ayarları, doğal dille ayar değiştirme ve AI ile otomatik tema oluşturma.",
                    defaultExpanded = false
                ) {
                    TogglePref(
                        stringResource(R.string.ai_enabled),
                        stringResource(R.string.ai_enabled_summary),
                        Settings.PREF_AI_ENABLED,
                        Defaults.PREF_AI_ENABLED
                    )
                    AiSettingsEditor()

                    SubHeader("Yapay Zeka ile Özelleştir")
                    NaturalLanguageConfigBox(ctx)

                    SubHeader("AI ile Otomatik Tema Oluştur")
                    AiThemeCreatorBox(ctx, "AI ile Tema Oluştur ve Uygula")
                }

                CollapsibleSection(
                    key = "translation_prediction",
                    title = "Anlık Çeviri ve Sonraki Kelime Tahmini",
                    description = "Çeviri anahtarı güvenli depoda saklanır; yerel tahmin öğrenmesi gizli alanlarda kapalıdır.",
                    defaultExpanded = false,
                ) {
                    TogglePref("Anlık çeviriyi etkinleştir", "Çeviri özelliğini açar.", Settings.PREF_LIVE_TRANSLATION_ENABLED, Defaults.PREF_LIVE_TRANSLATION_ENABLED)
                    TextPref("Kaynak dil (auto = otomatik algıla)", "Örnek: auto, tr, en", Settings.PREF_TRANSLATION_SOURCE_LANGUAGE, Defaults.PREF_TRANSLATION_SOURCE_LANGUAGE)
                    TextPref("Hedef dil", "Örnek: en, tr, de", Settings.PREF_TRANSLATION_TARGET_LANGUAGE, Defaults.PREF_TRANSLATION_TARGET_LANGUAGE)
                    TogglePref("Çeviri önbelleği", "Sınırlı bellek içi önbellek kullanır.", Settings.PREF_TRANSLATION_CACHE_ENABLED, Defaults.PREF_TRANSLATION_CACHE_ENABLED)
                    TogglePref("Çeviriyle değiştir (kapalıysa yanına ekle)", "Çeviri sonucu metni değiştirir veya eklenir.", Settings.PREF_TRANSLATION_REPLACE_MODE, Defaults.PREF_TRANSLATION_REPLACE_MODE)
                    TranslationApiKeyEditor(ctx)
                    TogglePref("Çoklu kelime tahmini", "Önceki kelimelere göre yerel n-gram tahminleri üretir.", Settings.PREF_MULTIWORD_PREDICTION_ENABLED, Defaults.PREF_MULTIWORD_PREDICTION_ENABLED)
                    IntField("Tahmin adedi (1–8)", Settings.PREF_PREDICTION_CANDIDATES, Defaults.PREF_PREDICTION_CANDIDATES)
                    IntField("Bağlam penceresi (1–8)", Settings.PREF_PREDICTION_CONTEXT_WINDOW, Defaults.PREF_PREDICTION_CONTEXT_WINDOW)
                    TogglePref("Kabul edilen kelimelerden öğren", "Şifre ve sayısal alanlarda öğrenme yapılmaz.", Settings.PREF_PREDICTION_LEARNING_ENABLED, Defaults.PREF_PREDICTION_LEARNING_ENABLED)
                }

                CollapsibleSection(
                    key = "local_backup",
                    title = "Yedekleme ve Geri Yükleme",
                    description = "Ayarlar ve özel temalar yerel JSON dosyasında saklanır. API anahtarı/token içermez.",
                    defaultExpanded = false,
                ) { LocalBackupControls(ctx) }

                Spacer(Modifier.height(16.dp))
            }
        }
    )
}

@Composable
private fun CollapsibleSection(
    key: String,
    title: String,
    description: String,
    defaultExpanded: Boolean,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(key) { mutableStateOf(defaultExpanded) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Text(
                    if (expanded) "▾" else "▸",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            if (expanded) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun SubHeader(title: String) {
    Spacer(Modifier.height(8.dp))
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
    )
}

@Composable
private fun AiThemeCreatorBox(ctx: android.content.Context, buttonText: String) {
    val scope = rememberCoroutineScope()
    var prompt by rememberSaveable { mutableStateOf("") }
    var importText by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var coolingDown by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var pendingPlan by remember { mutableStateOf<AiConfigAgent.ThemePlan?>(null) }
    var currentTheme by remember { mutableStateOf<PresetTheme?>(null) }
    var undoSnapshot by remember { mutableStateOf<AppliedThemeSnapshot?>(null) }
    var undoThemeId by remember { mutableStateOf<String?>(null) }
    var undoSettingsPlan by remember { mutableStateOf<AiConfigAgent.SettingsPlan?>(null) }
    var status by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    LaunchedEffect(undoSnapshot) {
        if (undoSnapshot != null) {
            delay(8_000)
            undoSnapshot = null
            undoThemeId = null
        }
    }

    fun generate(input: String) {
        if (busy || coolingDown || input.isBlank()) return
        activeJob = scope.launch {
            busy = true
            isError = false
            status = "Önizleme hazırlanıyor…"
            try {
                pendingPlan = AiConfigAgent.prepareTheme(ctx, input, currentTheme)
            } catch (cancel: CancellationException) {
                status = "İstek iptal edildi."
            } catch (error: Exception) {
                isError = true
                status = error.message ?: "Tema önizlemesi hazırlanamadı."
            } finally {
                busy = false
                activeJob = null
                coolingDown = true
                scope.launch { delay(2_000); coolingDown = false }
            }
        }
    }

    Text(
        "İsteğinizi yazın. Tema önce önizlenir; onayınız olmadan kaydedilip uygulanmaz. Sonraki kısa komutlarla mevcut temayı ince ayarlayabilirsiniz.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedTextField(
        value = prompt,
        onValueChange = { prompt = it },
        label = { Text("Tema isteği (örn. \"gece mavisi neon bir tema\")") },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        enabled = !busy
    )
    Spacer(Modifier.height(6.dp))
    Button(
        onClick = {
            generate(prompt)
        },
        enabled = !busy && !coolingDown && prompt.isNotBlank(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (busy) "Önizleme hazırlanıyor…" else if (coolingDown) "Kısa süre bekleyin…" else buttonText)
    }
    if (busy) OutlinedButton(onClick = { activeJob?.cancel() }, modifier = Modifier.fillMaxWidth()) { Text("İsteği İptal Et") }
    undoSnapshot?.let { snapshot ->
        OutlinedButton(onClick = {
            scope.launch {
                PresetThemeRepository.restoreAppliedTheme(ctx, snapshot)
                undoThemeId?.let { PresetThemeRepository.deleteCustomTheme(ctx, it) }
                undoSettingsPlan?.let { AiConfigAgent.undoSettingsPlan(ctx, it) }
                currentTheme = null
                undoSnapshot = null
                undoThemeId = null
                undoSettingsPlan = null
                status = "Tema ve önceki görünüm geri yüklendi."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Geri Al") }
    }
    currentTheme?.let { theme ->
        OutlinedButton(onClick = {
            val link = PresetThemeRepository.buildThemeLink(theme)
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
            ctx.startActivity(Intent.createChooser(share, "Temayı paylaş"))
        }, modifier = Modifier.fillMaxWidth()) { Text("Son temayı JSON bağlantısı olarak paylaş") }
    }
    OutlinedTextField(
        value = importText,
        onValueChange = { importText = it },
        label = { Text("Tema JSON'u veya openboard:// bağlantısı") },
        modifier = Modifier.fillMaxWidth(),
        minLines = 1,
        enabled = !busy,
    )
    OutlinedButton(
        onClick = {
            if (busy || importText.isBlank()) return@OutlinedButton
            activeJob = scope.launch {
                busy = true
                try {
                    val imported = PresetThemeRepository.importThemeFromPayload(importText)
                    pendingPlan = AiConfigAgent.ThemePlan(imported, "İçe aktarılan tema; uygulamadan önce önizleyin.")
                } catch (error: Exception) {
                    isError = true
                    status = error.message ?: "Tema içe aktarılamadı."
                } finally {
                    busy = false
                    activeJob = null
                }
            }
        },
        enabled = !busy && importText.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Tema bağlantısını/JSON'u içe aktar") }

    pendingPlan?.let { plan ->
        val theme = plan.theme
        AlertDialog(
            onDismissRequest = { pendingPlan = null },
            title = { Text("Uygulanacak Değişiklikler") },
            text = {
                Column {
                    Text(theme.name, style = MaterialTheme.typography.titleMedium)
                    plan.notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        listOf("background", "keys", "text", "accent").forEach { key ->
                            val value = theme.colors[key] ?: "#777777"
                            Box(
                                Modifier.weight(1f).height(42.dp).background(
                                    runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(Color.Gray),
                                    RoundedCornerShape(8.dp)
                                )
                            )
                        }
                    }
                    listOf("background", "keys", "text", "accent").forEach { key ->
                        theme.colors[key]?.let { Text("$key: $it", style = MaterialTheme.typography.bodySmall) }
                    }
                    plan.settingsPlan?.changes?.forEach { change ->
                        Text("${change.label}: ${change.oldValue} → ${change.newValue}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val snapshot = PresetThemeRepository.captureAppliedTheme(ctx)
                        PresetThemeRepository.saveCustomTheme(ctx, theme)
                        PresetThemeRepository.applyTheme(ctx, theme)
                        plan.settingsPlan?.let { AiConfigAgent.applySettingsPlan(ctx, it) }
                        undoSnapshot = snapshot
                        undoThemeId = theme.id
                        undoSettingsPlan = plan.settingsPlan
                        currentTheme = theme
                        pendingPlan = null
                        importText = ""
                        prompt = ""
                        status = "Tema uygulandı. 8 saniye içinde geri alabilirsiniz."
                        Toast.makeText(ctx, status, Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Onayla ve Uygula") }
            },
            dismissButton = { TextButton(onClick = { pendingPlan = null }) { Text("Vazgeç") } },
        )
    }
    if (status.isNotBlank()) {
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun NaturalLanguageConfigBox(ctx: android.content.Context) {
    val scope = rememberCoroutineScope()
    var instruction by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var coolingDown by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var pendingPlan by remember { mutableStateOf<AiConfigAgent.SettingsPlan?>(null) }
    var undoPlan by remember { mutableStateOf<AiConfigAgent.SettingsPlan?>(null) }
    var status by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    LaunchedEffect(undoPlan) {
        if (undoPlan != null) {
            delay(8_000)
            undoPlan = null
        }
    }
    Text(
        "Örn. \"animasyonları aç, neon efekt, tuş şekli kapsül, klavye yüksekliği 120, mor tema\" gibi doğal dilde yazın; ilgili ayarlar otomatik uygulanır.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedTextField(
        value = instruction,
        onValueChange = { instruction = it },
        label = { Text("Ayar değişikliğini doğal dille yazın") },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        enabled = !busy
    )
    Spacer(Modifier.height(6.dp))
    Button(
        onClick = {
            if (busy || coolingDown) return@Button
            activeJob = scope.launch {
                busy = true
                isError = false
                status = "Önizleme hazırlanıyor…"
                try {
                    pendingPlan = AiConfigAgent.prepareNaturalLanguage(ctx, instruction)
                    status = "Değişiklikleri inceleyip onaylayın."
                } catch (cancel: CancellationException) {
                    status = "İstek iptal edildi."
                } catch (err: Exception) {
                    isError = true
                    status = err.message ?: "Önizleme hazırlanamadı."
                } finally {
                    busy = false
                    activeJob = null
                    coolingDown = true
                    scope.launch { delay(2_000); coolingDown = false }
                }
            }
        },
        enabled = !busy && !coolingDown && instruction.isNotBlank(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (busy) "Önizleme hazırlanıyor…" else if (coolingDown) "Kısa süre bekleyin…" else "Yapay Zeka ile Özelleştir")
    }
    if (busy) OutlinedButton(onClick = { activeJob?.cancel() }, modifier = Modifier.fillMaxWidth()) { Text("İsteği İptal Et") }
    undoPlan?.let { plan ->
        OutlinedButton(onClick = {
            AiConfigAgent.undoSettingsPlan(ctx, plan)
            undoPlan = null
            status = "Ayarlar önceki hâline döndürüldü."
        }, modifier = Modifier.fillMaxWidth()) { Text("Geri Al") }
    }
    pendingPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { pendingPlan = null },
            title = { Text("Uygulanacak Değişiklikler") },
            text = {
                Column {
                    plan.notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (plan.changes.isEmpty()) Text("Değişiklik bulunamadı.")
                    plan.changes.forEach { change ->
                        Text("${change.label}: ${change.oldValue} → ${change.newValue}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    AiConfigAgent.applySettingsPlan(ctx, plan)
                    undoPlan = plan
                    pendingPlan = null
                    instruction = ""
                    status = "Ayarlar uygulandı. 8 saniye içinde geri alabilirsiniz."
                    isError = false
                }) { Text("Onayla ve Uygula") }
            },
            dismissButton = { TextButton(onClick = { pendingPlan = null }) { Text("Vazgeç") } },
        )
    }
    if (status.isNotBlank()) {
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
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
private fun LocalBackupControls(ctx: android.content.Context) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    Button(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            status = runCatching { "Yedek kaydedildi: ${helium314.keyboard.latin.utils.customization.LocalBackupManager.save(ctx).absolutePath}" }
                .getOrElse { "Yedekleme başarısız: ${it.message}" }
            busy = false
        }
    }, modifier = Modifier.fillMaxWidth()) { Text("Yerel Yedeğe Kaydet") }
    OutlinedButton(enabled = !busy && helium314.keyboard.latin.utils.customization.LocalBackupManager.backupExists(), onClick = {
        busy = true
        scope.launch {
            status = runCatching {
                val result = helium314.keyboard.latin.utils.customization.LocalBackupManager.restoreFromDisk(ctx)
                "${result.restoredPreferences} ayar ve ${result.restoredThemes} tema geri yüklendi."
            }.getOrElse { "Geri yükleme başarısız: ${it.message}" }
            busy = false
        }
    }, modifier = Modifier.fillMaxWidth()) { Text("Yerel Yedekten Geri Yükle") }
    OutlinedButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            status = runCatching {
                val result = helium314.keyboard.latin.utils.customization.LocalBackupManager.loadDefaultProfile(ctx)
                "Varsayılan profil yüklendi (${result.restoredPreferences} ayar)."
            }.getOrElse { "Profil yüklenemedi: ${it.message}" }
            busy = false
        }
    }, modifier = Modifier.fillMaxWidth()) { Text("Varsayılan Profili Yükle") }
    Text("Dosya: ${helium314.keyboard.latin.utils.customization.LocalBackupManager.BACKUP_PATH}", style = MaterialTheme.typography.bodySmall)
    if (status.isNotBlank()) Text(status)
}

@Composable
private fun TranslationApiKeyEditor(ctx: android.content.Context) {
    var value by remember { mutableStateOf("") }
    OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text("Çeviri API anahtarı (güvenli depoda)") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row {
        Button(onClick = {
            LiveTranslationManager.setApiKey(ctx, value)
            value = ""
            Toast.makeText(ctx, "Çeviri anahtarı güvenli depoya kaydedildi.", Toast.LENGTH_SHORT).show()
        }) { Text("Anahtarı güvenle kaydet") }
        OutlinedButton(onClick = { LiveTranslationManager.clearApiKey(ctx); value = "" }) { Text("Temizle") }
    }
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
    var apiKey by remember { mutableStateOf(SecureKeyStore.getApiKey(ctx).orEmpty()) }
    var maxTokens by rememberSaveable { mutableStateOf(prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS).toString()) }
    var temp by rememberSaveable { mutableStateOf(prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE).toString()) }
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var testCoolingDown by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf("") }
    var testFailed by remember { mutableStateOf(false) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    var settingsImport by rememberSaveable { mutableStateOf("") }
    var settingsPlan by remember { mutableStateOf<AiConfigAgent.SettingsPlan?>(null) }
    var settingsUndo by remember { mutableStateOf<AiConfigAgent.SettingsPlan?>(null) }
    var historyRefresh by remember { mutableIntStateOf(0) }
    val history = remember(ctx, historyRefresh) { AiRequestHistory.read(ctx) }
    LaunchedEffect(settingsUndo) {
        if (settingsUndo != null) {
            delay(8_000)
            settingsUndo = null
        }
    }
    OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text("OpenAI uyumlu API adresi (HTTPS)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API anahtarı (güvenli depoda saklanır)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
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
                Toast.makeText(ctx, "API adresi geçerli bir HTTPS adresi olmalıdır.", Toast.LENGTH_SHORT).show()
                return@Button
            }
            val normalizedUrl = AiAssistantClient.normalizeEndpoint(apiUrl)
            val safeTemperature = (temp.toFloatOrNull() ?: Defaults.PREF_AI_TEMPERATURE).coerceIn(0f, 2f)
            val safeMaxTokens = (maxTokens.toIntOrNull() ?: Defaults.PREF_AI_MAX_TOKENS).coerceIn(1024, 2048)
            prefs.edit()
                .putString(Settings.PREF_AI_API_URL, normalizedUrl)
                .putString(Settings.PREF_AI_MODEL, model.trim())
                .putString(Settings.PREF_AI_SYSTEM_PROMPT, systemPrompt)
                .putFloat(Settings.PREF_AI_TEMPERATURE, safeTemperature)
                .putInt(Settings.PREF_AI_MAX_TOKENS, safeMaxTokens)
                .apply()
            apiUrl = normalizedUrl
            temp = safeTemperature.toString()
            maxTokens = safeMaxTokens.toString()
            SecureKeyStore.setApiKey(ctx, AiAssistantClient.normalizeApiKey(apiKey))
            Toast.makeText(ctx, "Yapay zeka ayarları kaydedildi.", Toast.LENGTH_SHORT).show()
        }) { Text("Yapay zeka ayarlarını kaydet") }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = {
            SecureKeyStore.clearApiKey(ctx)
            apiKey = ""
            Toast.makeText(ctx, "API anahtarı temizlendi.", Toast.LENGTH_SHORT).show()
        }) { Text("Anahtarı temizle") }
    }
    OutlinedButton(
        onClick = {
            if (testing) return@OutlinedButton
            testing = true
            testStatus = "Bağlantı sınanıyor…"
            testFailed = false
            testJob = scope.launch {
                try {
                    val result = AiAssistantClient.testConnection(
                        ctx,
                        AiAssistantClient.ConnectionConfig(apiUrl = apiUrl, model = model, apiKey = apiKey),
                    )
                    val jsonStatus = when (result.responseFormatSupported) {
                        true -> "JSON modu destekleniyor"
                        false -> "JSON modu desteklenmiyor; yedek istek kullanıldı"
                        null -> "JSON modu durumu belirlenemedi"
                    }
                    val modelStatus = if (result.ok) "model yanıt verdi" else "model yanıt vermedi"
                    val status = "HTTP ${result.httpCode ?: "—"} • $modelStatus • $jsonStatus • ${result.elapsedMs ?: 0} ms • yaklaşık ${result.estimatedTokens} belirteç"
                    testStatus = if (result.ok) "$status\nMaliyet, sağlayıcı/model tarifesine bağlıdır." else "$status\n${result.error.orEmpty()}"
                    testFailed = !result.ok
                    historyRefresh++
                } catch (cancel: CancellationException) {
                    testStatus = "Bağlantı testi iptal edildi."
                } finally {
                    testing = false
                    testJob = null
                    testCoolingDown = true
                    scope.launch { delay(2_000); testCoolingDown = false }
                }
            }
        },
        enabled = !testing && !testCoolingDown,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
    ) { Text(if (testing) "Bağlantı sınanıyor…" else if (testCoolingDown) "Kısa süre bekleyin…" else "AI Bağlantısını Test Et") }
    if (testing) OutlinedButton(onClick = { testJob?.cancel() }, modifier = Modifier.fillMaxWidth()) { Text("Testi İptal Et") }
    if (testStatus.isNotBlank()) {
        Text(
            testStatus,
            style = MaterialTheme.typography.bodySmall,
            color = if (testFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        OutlinedButton(onClick = {
            val json = AiConfigAgent.exportSettingsJson(ctx)
            val link = AiConfigAgent.buildSettingsLink(ctx)
            val share = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "$json\n\n$link")
            ctx.startActivity(Intent.createChooser(share, "AI ayarlarını paylaş"))
        }, modifier = Modifier.weight(1f)) { Text("Ayarları JSON/link olarak paylaş") }
        OutlinedButton(onClick = {
            try {
                settingsPlan = AiConfigAgent.prepareSettingsImport(ctx, settingsImport)
            } catch (error: Exception) {
                Toast.makeText(ctx, error.message ?: "Ayarlar içe aktarılamadı.", Toast.LENGTH_LONG).show()
            }
        }, enabled = settingsImport.isNotBlank(), modifier = Modifier.weight(1f)) { Text("JSON içe aktar") }
    }
    OutlinedTextField(
        value = settingsImport,
        onValueChange = { settingsImport = it },
        label = { Text("Ayar JSON'u veya openboard://ai-settings/ bağlantısı") },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
    )
    settingsUndo?.let { plan ->
        OutlinedButton(onClick = {
            AiConfigAgent.undoSettingsPlan(ctx, plan)
            settingsUndo = null
            Toast.makeText(ctx, "Ayarlar geri alındı.", Toast.LENGTH_SHORT).show()
        }, modifier = Modifier.fillMaxWidth()) { Text("İçe aktarılan ayarları geri al") }
    }
    settingsPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { settingsPlan = null },
            title = { Text("Uygulanacak Değişiklikler") },
            text = { Column {
                plan.notice?.let { Text(it) }
                plan.changes.forEach { change -> Text("${change.label}: ${change.oldValue} → ${change.newValue}") }
            } },
            confirmButton = { TextButton(onClick = {
                AiConfigAgent.applySettingsPlan(ctx, plan)
                settingsUndo = plan
                settingsPlan = null
                settingsImport = ""
                Toast.makeText(ctx, "Ayarlar içe aktarıldı.", Toast.LENGTH_SHORT).show()
            }) { Text("Onayla ve Uygula") } },
            dismissButton = { TextButton(onClick = { settingsPlan = null }) { Text("Vazgeç") } },
        )
    }
    SubHeader("Son AI istekleri")
    Text("Yaklaşık belirteç sayısı gösterilir; para maliyeti sağlayıcı ve model tarifesine bağlıdır. İstemler, yanıtlar ve API anahtarları saklanmaz.", style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = { historyRefresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Geçmişi Yenile (${history.size}/20)") }
    OutlinedButton(onClick = {
        AiRequestHistory.clear(ctx)
        historyRefresh++
    }, modifier = Modifier.fillMaxWidth()) { Text("Geçmişi Temizle") }
    history.asReversed().forEach { item ->
        val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(item.timestamp))
        Text(
            "$time · ${item.operation} · HTTP ${item.httpCode ?: "—"} · ${item.latencyMs} ms · ~${item.estimatedTokens} belirteç" +
                (item.error?.let { "\n$it" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 3.dp),
        )
    }
}

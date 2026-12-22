package helium314.keyboard.latin.ai

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

object LiveTranslationManager {
    private const val SECRET_ALIAS = "translation_api_key"
    private const val CACHE_SIZE = 128
    private val cache = object : LinkedHashMap<String, String>(CACHE_SIZE, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > CACHE_SIZE
    }

    fun setApiKey(context: Context, key: String) = SecureKeyStore.putSecret(context, SECRET_ALIAS, key.trim())
    fun clearApiKey(context: Context) = SecureKeyStore.clearSecret(context, SECRET_ALIAS)

    suspend fun translate(context: Context, text: String): String = withContext(Dispatchers.IO) {
        val prefs = context.prefs()
        require(prefs.getBoolean(Settings.PREF_LIVE_TRANSLATION_ENABLED, Defaults.PREF_LIVE_TRANSLATION_ENABLED)) {
            "Anlık çeviri ayarlardan kapalı."
        }
        require(text.isNotBlank()) { "Çevrilecek metin boş." }
        val source = prefs.getString(Settings.PREF_TRANSLATION_SOURCE_LANGUAGE, Defaults.PREF_TRANSLATION_SOURCE_LANGUAGE).orEmpty().trim()
        val target = prefs.getString(Settings.PREF_TRANSLATION_TARGET_LANGUAGE, Defaults.PREF_TRANSLATION_TARGET_LANGUAGE).orEmpty().trim()
        require(target.isNotBlank()) { "Hedef dil seçilmedi." }
        val key = listOf(source, target, text.trim()).joinToString("\u001f")
        synchronized(cache) { cache[key] }?.takeIf {
            prefs.getBoolean(Settings.PREF_TRANSLATION_CACHE_ENABLED, Defaults.PREF_TRANSLATION_CACHE_ENABLED)
        }?.let { return@withContext it }

        val apiKey = SecureKeyStore.getSecret(context, SECRET_ALIAS).trim()
        require(apiKey.isNotBlank()) { "Çeviri API anahtarı güvenli depoda bulunamadı." }
        val system = "Metni $source dilinden $target diline çevir. source auto ise dili algıla. Yalnızca çeviriyi döndür."
        val result = AiAssistantClient.requestWithKey(
            context = context,
            apiKey = apiKey,
            systemPrompt = system,
            inputText = text,
            operation = "Anlık çeviri",
            timeoutMs = TimeUnit.SECONDS.toMillis(20).toInt(),
        )
        require(result.ok) { result.error ?: "Çeviri isteği başarısız oldu." }
        if (prefs.getBoolean(Settings.PREF_TRANSLATION_CACHE_ENABLED, Defaults.PREF_TRANSLATION_CACHE_ENABLED)) {
            synchronized(cache) { cache[key] = result.text }
        }
        result.text
    }
}

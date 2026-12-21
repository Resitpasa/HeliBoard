package helium314.keyboard.latin.ai

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** OpenAI-compatible chat client. All blocking networking is confined to [Dispatchers.IO]. */
object AiAssistantClient {
    data class Result(val ok: Boolean, val text: String, val error: String? = null, val httpCode: Int? = null)

    data class ConnectionConfig(
        val apiUrl: String,
        val model: String,
        val apiKey: String,
        val temperature: Float = 0f,
        val maxTokens: Int = 64,
    )

    fun normalizeApiKey(value: String): String {
        val key = value.trim()
        return if (key.startsWith("Bearer ", ignoreCase = true)) key.substringAfter(' ').trim() else key
    }

    fun normalizeEndpoint(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isBlank()) return ""
        val withoutTrailingSlash = trimmed.trimEnd('/')
        return if (withoutTrailingSlash.endsWith("/chat/completions", ignoreCase = true)) {
            withoutTrailingSlash
        } else "$withoutTrailingSlash/chat/completions"
    }

    fun isHttpsUrl(value: String): Boolean = runCatching {
        val url = URL(normalizeEndpoint(value))
        url.protocol.equals("https", ignoreCase = true) && url.host.isNotBlank() && url.userInfo == null
    }.getOrDefault(false)

    fun isConfigured(context: Context): Boolean {
        val prefs = context.prefs()
        val url = prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty()
        val key = normalizeApiKey(SecureKeyStore.getApiKey(context).orEmpty())
        val model = prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty().trim()
        return isHttpsUrl(url) && key.isNotBlank() && model.isNotBlank()
    }

    suspend fun run(context: Context, userPrompt: String, inputText: String): Result = withContext(Dispatchers.IO) {
        val prefs = context.prefs()
        if (!prefs.getBoolean(Settings.PREF_AI_ENABLED, Defaults.PREF_AI_ENABLED)) {
            return@withContext Result(false, "", "Yapay Zeka Asistanı kapalı. Ayarlar bölümünden etkinleştirin.")
        }
        val config = ConnectionConfig(
            apiUrl = prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty(),
            model = prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty(),
            apiKey = SecureKeyStore.getApiKey(context).orEmpty(),
            temperature = prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE),
            maxTokens = prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS).coerceIn(1024, 2048),
        )
        request(config, userPrompt, inputText, jsonMode = false)
    }

    /** Tests draft settings without saving them and does not require the feature toggle to be enabled. */
    suspend fun testConnection(config: ConnectionConfig): Result = withContext(Dispatchers.IO) {
        request(config.copy(temperature = 0f, maxTokens = 64), "Sadece OK yaz.", "OK", jsonMode = false)
    }

    suspend fun requestJson(context: Context, systemPrompt: String, inputText: String): Result = withContext(Dispatchers.IO) {
        val prefs = context.prefs()
        if (!prefs.getBoolean(Settings.PREF_AI_ENABLED, Defaults.PREF_AI_ENABLED)) {
            return@withContext Result(false, "", "Yapay Zeka Asistanı kapalı. Ayarlar bölümünden etkinleştirin.")
        }
        request(
            ConnectionConfig(
                prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty(),
                prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty(),
                SecureKeyStore.getApiKey(context).orEmpty(),
                prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE),
                prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS).coerceAtLeast(1024),
            ),
            systemPrompt,
            inputText,
            jsonMode = true,
        )
    }

    private fun request(config: ConnectionConfig, systemPrompt: String, inputText: String, jsonMode: Boolean): Result {
        val endpoint = normalizeEndpoint(config.apiUrl)
        val apiKey = normalizeApiKey(config.apiKey)
        val model = config.model.trim()
        if (endpoint.isBlank()) return Result(false, "", "API adresi boş bırakılamaz.")
        if (!isHttpsUrl(endpoint)) return Result(false, "", "Güvenlik nedeniyle API adresi geçerli bir HTTPS adresi olmalıdır.")
        if (model.isBlank()) return Result(false, "", "Model adı boş bırakılamaz.")
        if (apiKey.isBlank()) return Result(false, "", "API anahtarı boş bırakılamaz.")
        if (inputText.isBlank()) return Result(false, "", "İstek metni boş bırakılamaz.")

        val payload = JSONObject()
            .put("model", model)
            .put("messages", org.json.JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt.trim()))
                .put(JSONObject().put("role", "user").put("content", inputText.trim())))
            .put("temperature", config.temperature.coerceIn(0f, 2f).toDouble())
            .put("max_tokens", config.maxTokens.coerceIn(1, 2048))
            .put("stream", false)
        if (jsonMode) payload.put("response_format", JSONObject().put("type", "json_object"))

        return try {
            val first = execute(endpoint, apiKey, payload)
            if (jsonMode && (first.httpCode == 400 || first.httpCode == 422)) {
                payload.remove("response_format")
                execute(endpoint, apiKey, payload)
            } else first
        } catch (e: Exception) {
            Result(false, "", "Ağ isteği başarısız oldu: ${safeError(e.message ?: e.javaClass.simpleName, apiKey)}")
        }
    }

    private fun execute(endpoint: String, apiKey: String, payload: JSONObject): Result {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 45_000
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.use { input -> BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: raw.take(240)
                return Result(false, "", "API isteği başarısız (HTTP $code): ${translateApiError(detail, apiKey)}", code)
            }
            val root = runCatching { JSONObject(raw) }.getOrNull()
                ?: return Result(false, "", "API yanıtı geçerli JSON değil (HTTP $code).", code)
            val choice = root.optJSONArray("choices")?.optJSONObject(0)
            val message = choice?.optJSONObject("message")
            val text = sequenceOf(
                message?.optString("content"),
                message?.optString("reasoning_content"),
                choice?.optString("text"),
            ).mapNotNull { it?.takeIf(String::isNotBlank) }.firstOrNull().orEmpty().trim()
            if (text.isBlank()) Result(false, "", "API yanıtı boş (HTTP $code); model içerik döndürmedi.", code)
            else Result(true, text, httpCode = code)
        } catch (e: Exception) {
            Result(false, "", "Ağ isteği başarısız oldu: ${safeError(e.message ?: e.javaClass.simpleName, apiKey)}")
        } finally {
            connection?.disconnect()
        }
    }

    private fun safeError(message: String, apiKey: String): String {
        val key = normalizeApiKey(apiKey)
        return message.replace(key, "[gizlendi]")
            .replace(Regex("(?i)Bearer\\s+\\S+"), "Bearer [gizlendi]")
            .replace(Regex("(?i)(AQ\\.|AIza|sk-or-)[A-Za-z0-9_./+=-]{8,}"), "[gizli anahtar]")
            .replace(Regex("[\\r\\n]+"), " ")
            .take(300)
    }

    private fun translateApiError(message: String, apiKey: String): String {
        val lower = message.lowercase()
        val translated = when {
            "invalid_api_key" in lower || "incorrect api key" in lower || "unauthorized" in lower -> "API anahtarı geçersiz veya yetkisiz."
            "rate limit" in lower || "too many requests" in lower -> "İstek sınırı aşıldı; lütfen biraz sonra yeniden deneyin."
            "insufficient_quota" in lower || "quota" in lower -> "API kullanım kotası yetersiz."
            "model" in lower && ("not found" in lower || "does not exist" in lower) -> "Belirtilen model bulunamadı."
            "response_format" in lower || "json_object" in lower -> "Sunucu JSON yanıt biçimini desteklemiyor."
            else -> "Sunucu ayrıntısı: $message"
        }
        return safeError(translated, apiKey)
    }
}

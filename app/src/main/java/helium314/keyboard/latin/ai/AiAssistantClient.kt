package helium314.keyboard.latin.ai

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.customization.LatinImeBridge
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import android.os.SystemClock

/** OpenAI-compatible chat client. All blocking networking is confined to [Dispatchers.IO]. */
object AiAssistantClient {
    data class Result(
        val ok: Boolean,
        val text: String,
        val error: String? = null,
        val httpCode: Int? = null,
        val responseFormatSupported: Boolean? = null,
        val elapsedMs: Long? = null,
        val estimatedTokens: Int = 0,
    )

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

    suspend fun run(
        context: Context,
        userPrompt: String,
        inputText: String,
        userConfirmed: Boolean = false,
    ): Result = withContext(Dispatchers.IO) {
        if (LatinImeBridge.isCurrentFieldSensitive()) {
            return@withContext Result(false, "", "Gizlilik için parola veya PIN alanında ağ isteği gönderilmedi.")
        }
        if (helium314.keyboard.latin.utils.power.EffectiveSettingsManager.shouldRequireAiConfirmation(context) && !userConfirmed) {
            return@withContext Result(false, "", "Pil/Oyun modu etkin olduğu için AI isteği kullanıcı onayı bekliyor.")
        }
        val prefs = context.prefs()
        if (!prefs.getBoolean(Settings.PREF_AI_ENABLED, Defaults.PREF_AI_ENABLED)) {
            val disabled = Result(false, "", "Yapay Zekâ Asistanı kapalı. Ayarlar bölümünden etkinleştirin.", estimatedTokens = estimateTokens(userPrompt, inputText, ""))
            AiRequestHistory.add(context, disabled, "Klavye asistanı", disabled.estimatedTokens)
            return@withContext disabled
        }
        val config = ConnectionConfig(
            apiUrl = prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty(),
            model = prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty(),
            apiKey = SecureKeyStore.getApiKey(context).orEmpty(),
            temperature = prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE),
            maxTokens = prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS).coerceIn(1024, 2048),
        )
        val result = request(config, userPrompt, inputText, jsonMode = false, cancellationJob = currentCoroutineContext()[Job])
        currentCoroutineContext().ensureActive()
        AiRequestHistory.add(context, result, "Klavye asistanı", estimateTokens(userPrompt, inputText, result.text))
        result
    }

    /** Tests draft settings without saving them and does not require the feature toggle to be enabled. */
    suspend fun testConnection(context: Context, config: ConnectionConfig): Result = withContext(Dispatchers.IO) {
        val result = request(
            config.copy(temperature = 0f, maxTokens = 96),
            "Sadece geçerli JSON döndür, açıklama veya markdown kullanma. Şema: {\"status\":\"OK\"}.",
            "OK",
            jsonMode = true,
            cancellationJob = currentCoroutineContext()[Job],
        )
        currentCoroutineContext().ensureActive()
        AiRequestHistory.add(context, result, "Bağlantı testi", result.estimatedTokens)
        result
    }

    suspend fun requestJson(
        context: Context,
        systemPrompt: String,
        inputText: String,
        operation: String = "AI özelleştirme",
        userConfirmed: Boolean = false,
    ): Result = withContext(Dispatchers.IO) {
        if (helium314.keyboard.latin.utils.power.EffectiveSettingsManager.shouldRequireAiConfirmation(context) && !userConfirmed) {
            return@withContext Result(false, "", "Pil/Oyun modu etkin olduğu için AI isteği kullanıcı onayı bekliyor.")
        }
        val prefs = context.prefs()
        if (!prefs.getBoolean(Settings.PREF_AI_ENABLED, Defaults.PREF_AI_ENABLED)) {
            val disabled = Result(false, "", "Yapay Zekâ Asistanı kapalı. Yerel öneri hazırlandı.", estimatedTokens = estimateTokens(systemPrompt, inputText, ""))
            AiRequestHistory.add(context, disabled, operation, disabled.estimatedTokens)
            return@withContext disabled
        }
        val result = request(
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
            cancellationJob = currentCoroutineContext()[Job],
        )
        currentCoroutineContext().ensureActive()
        AiRequestHistory.add(context, result, operation, result.estimatedTokens)
        result
    }

    suspend fun requestWithKey(context: Context, apiKey: String, systemPrompt: String, inputText: String, operation: String, timeoutMs: Int): Result = withContext(Dispatchers.IO) {
        val prefs = context.prefs()
        val result = request(
            ConnectionConfig(
                prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty(),
                prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty(),
                apiKey,
                0f,
                512,
            ),
            systemPrompt,
            inputText,
            jsonMode = false,
            cancellationJob = currentCoroutineContext()[Job],
            timeoutMs = timeoutMs,
        )
        currentCoroutineContext().ensureActive()
        AiRequestHistory.add(context, result, operation, result.estimatedTokens)
        result
    }

    private fun request(
        config: ConnectionConfig,
        systemPrompt: String,
        inputText: String,
        jsonMode: Boolean,
        cancellationJob: Job?,
        timeoutMs: Int = 45_000,
    ): Result {
        val startTime = SystemClock.elapsedRealtime()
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
            val first = execute(endpoint, apiKey, payload, cancellationJob, timeoutMs)
            val final = if (jsonMode && (first.httpCode == 400 || first.httpCode == 422)) {
                payload.remove("response_format")
                execute(endpoint, apiKey, payload, cancellationJob, timeoutMs).copy(responseFormatSupported = false)
            } else if (jsonMode) {
                first.copy(responseFormatSupported = when (first.httpCode) {
                    400, 422 -> false
                    else -> if (first.ok) true else null
                })
            } else first
            final.copy(
                elapsedMs = SystemClock.elapsedRealtime() - startTime,
                estimatedTokens = estimateTokens(systemPrompt, inputText, final.text),
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result(
                false, "", "Ağ isteği başarısız oldu: ${safeError(e.message ?: e.javaClass.simpleName, apiKey)}",
                elapsedMs = SystemClock.elapsedRealtime() - startTime,
                estimatedTokens = estimateTokens(systemPrompt, inputText, ""),
            )
        }
    }

    private fun estimateTokens(system: String, input: String, output: String): Int =
        ((system.length + input.length + output.length + 3) / 4).coerceAtLeast(1)

    @OptIn(InternalCoroutinesApi::class)
    private fun execute(endpoint: String, apiKey: String, payload: JSONObject, cancellationJob: Job?, timeoutMs: Int): Result {
        var connection: HttpURLConnection? = null
        val connectionRef = java.util.concurrent.atomic.AtomicReference<HttpURLConnection?>()
        val cancellationHandle = cancellationJob?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
            if (cause is CancellationException) connectionRef.get()?.disconnect()
        }
        return try {
            cancellationJob?.ensureActive()
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs.coerceIn(1_000, 60_000)
                readTimeout = timeoutMs.coerceIn(1_000, 60_000)
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            connectionRef.set(connection)
            cancellationJob?.ensureActive()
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
            if (e is CancellationException) throw e
            Result(false, "", "Ağ isteği başarısız oldu: ${safeError(e.message ?: e.javaClass.simpleName, apiKey)}")
        } finally {
            cancellationHandle?.dispose()
            connectionRef.set(null)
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

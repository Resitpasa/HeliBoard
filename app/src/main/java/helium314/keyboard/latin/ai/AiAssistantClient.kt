package helium314.keyboard.latin.ai

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AiAssistantClient {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Serializable
    data class ChatRequest(
        val model: String,
        val messages: List<Msg>,
        val temperature: Float? = null,
        @SerialName("max_tokens") val maxTokens: Int? = null,
        val stream: Boolean = false
    )
    @Serializable data class Msg(val role: String, val content: String)
    @Serializable data class ChatResponse(val choices: List<Choice>? = null, val error: ApiError? = null)
    @Serializable data class Choice(val message: Msg? = null, val text: String? = null)
    @Serializable data class ApiError(val message: String? = null, val type: String? = null)

    data class Result(val ok: Boolean, val text: String, val error: String? = null)

    fun isConfigured(context: Context): Boolean {
        val prefs = context.prefs()
        val url = prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty().trim()
        val key = SecureKeyStore.getSecret(context, Defaults.PREF_AI_API_KEY_ALIAS)
        val model = prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty().trim()
        return url.isNotBlank() && key.isNotBlank() && model.isNotBlank()
    }

    fun run(context: Context, userPrompt: String, inputText: String): Result {
        val prefs = context.prefs()
        val enabled = prefs.getBoolean(Settings.PREF_AI_ENABLED, Defaults.PREF_AI_ENABLED)
        if (!enabled) return Result(false, "", "AI assistant is disabled in settings.")
        val urlStr = prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL).orEmpty().trim()
        val model = prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL).orEmpty().trim()
        val systemPrompt = prefs.getString(Settings.PREF_AI_SYSTEM_PROMPT, Defaults.PREF_AI_SYSTEM_PROMPT).orEmpty()
        val apiKey = SecureKeyStore.getSecret(context, Defaults.PREF_AI_API_KEY_ALIAS).trim()
        val temp = prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE)
        val maxTokens = prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS)
        if (urlStr.isBlank()) return Result(false, "", "API URL is missing.")
        if (model.isBlank()) return Result(false, "", "Model name is missing.")
        if (apiKey.isBlank()) return Result(false, "", "API key is missing.")
        if (inputText.isBlank()) return Result(false, "", "No text to process.")

        val req = ChatRequest(
            model = model,
            messages = listOf(
                Msg("system", systemPrompt),
                Msg("user", "$userPrompt\n\n---\n$inputText")
            ),
            temperature = temp,
            maxTokens = maxTokens
        )
        val body = json.encodeToString(ChatRequest.serializer(), req)
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 45000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Accept", "application/json")
            }
            conn.outputStream.use { os -> os.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = stream.use { ins -> BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText() }
            if (code !in 200..299) {
                val err = runCatching { json.decodeFromString(ChatResponse.serializer(), raw).error?.message }.getOrNull()
                return Result(false, "", err ?: "HTTP $code: ${raw.take(300)}")
            }
            val parsed = runCatching { json.decodeFromString(ChatResponse.serializer(), raw) }.getOrNull()
            val text = parsed?.choices?.firstOrNull()?.let { it.message?.content ?: it.text }.orEmpty().trim()
            if (text.isBlank()) Result(false, "", "Empty response from API.") else Result(true, text)
        } catch (e: Exception) {
            Result(false, "", e.message ?: e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }
}

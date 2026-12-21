package helium314.keyboard.latin.ai

import android.content.Context
import helium314.keyboard.latin.utils.prefs
import org.json.JSONArray
import org.json.JSONObject

/** Stores only operational metadata. Prompts, responses, endpoints, and credentials are excluded. */
object AiRequestHistory {
    private const val PREF_HISTORY = "ai_request_history_json"
    private const val MAX_RECORDS = 20

    data class Record(
        val timestamp: Long,
        val operation: String,
        val httpCode: Int?,
        val error: String?,
        val estimatedTokens: Int,
        val latencyMs: Long,
        val jsonModeSupported: Boolean?,
    )

    @Synchronized
    fun add(context: Context, result: AiAssistantClient.Result, operation: String, estimatedTokens: Int) {
        val all = read(context).toMutableList()
        all += Record(
            timestamp = System.currentTimeMillis(),
            operation = operation.take(40),
            httpCode = result.httpCode,
            error = safeError(result.error),
            estimatedTokens = estimatedTokens.coerceAtLeast(0),
            latencyMs = result.elapsedMs ?: 0L,
            jsonModeSupported = result.responseFormatSupported,
        )
        val json = JSONArray()
        all.takeLast(MAX_RECORDS).forEach { item ->
            json.put(JSONObject()
                .put("time", item.timestamp)
                .put("operation", item.operation)
                .put("http", item.httpCode ?: JSONObject.NULL)
                .put("error", item.error ?: JSONObject.NULL)
                .put("tokens", item.estimatedTokens)
                .put("latency", item.latencyMs)
                .put("json", item.jsonModeSupported ?: JSONObject.NULL))
        }
        context.prefs().edit().putString(PREF_HISTORY, json.toString()).apply()
    }

    fun read(context: Context): List<Record> = runCatching {
        val raw = context.prefs().getString(PREF_HISTORY, "[]").orEmpty()
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            Record(
                timestamp = item.optLong("time"),
                operation = item.optString("operation", "AI isteği"),
                httpCode = if (item.isNull("http")) null else item.optInt("http"),
                error = item.optString("error").takeIf { it.isNotBlank() && it != "null" },
                estimatedTokens = item.optInt("tokens").coerceAtLeast(0),
                latencyMs = item.optLong("latency").coerceAtLeast(0L),
                jsonModeSupported = if (item.isNull("json")) null else item.optBoolean("json"),
            )
        }.takeLast(MAX_RECORDS)
    }.getOrDefault(emptyList())

    fun clear(context: Context) {
        context.prefs().edit().remove(PREF_HISTORY).apply()
    }

    private fun safeError(error: String?): String? {
        if (error.isNullOrBlank()) return null
        val safe = error.substringBefore("Sunucu ayrıntısı:").trim().ifBlank { "API sunucu hatası." }
        return safe.replace(Regex("(?i)Bearer\\s+\\S+"), "Bearer [gizlendi]").take(120)
    }
}

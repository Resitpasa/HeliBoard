package helium314.keyboard.latin.suggestions

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.json.JSONObject

/** Small privacy-preserving local phrase model. It learns only explicit accepted words. */
object MultiWordPredictor {
    private const val PREF_NGRAMS = "multiword_prediction_ngrams"
    private const val MAX_ENTRIES = 512

    fun recordAcceptedWord(context: Context, previousWords: List<String>, acceptedWord: String, sensitiveField: Boolean) {
        val prefs = context.prefs()
        if (sensitiveField || !prefs.getBoolean(Settings.PREF_PREDICTION_LEARNING_ENABLED, Defaults.PREF_PREDICTION_LEARNING_ENABLED)) return
        val current = previousWords.filter(String::isNotBlank)
        val window = prefs.getInt(Settings.PREF_PREDICTION_CONTEXT_WINDOW, Defaults.PREF_PREDICTION_CONTEXT_WINDOW).coerceIn(1, 8)
        if (current.isEmpty() || acceptedWord.isBlank()) return
        val key = (current.takeLast(window) + acceptedWord.trim()).joinToString(" ").lowercase()
        val data = runCatching { JSONObject(prefs.getString(PREF_NGRAMS, "{}")) }.getOrDefault(JSONObject())
        data.put(key, data.optInt(key, 0).coerceAtMost(1_000_000) + 1)
        while (data.length() > MAX_ENTRIES) data.remove(data.keys().asSequence().firstOrNull())
        prefs.edit().putString(PREF_NGRAMS, data.toString()).apply()
    }

    fun predict(context: Context, previousWords: List<String>, sensitiveField: Boolean): List<String> {
        val prefs = context.prefs()
        if (sensitiveField || !prefs.getBoolean(Settings.PREF_MULTIWORD_PREDICTION_ENABLED, Defaults.PREF_MULTIWORD_PREDICTION_ENABLED)) return emptyList()
        val window = prefs.getInt(Settings.PREF_PREDICTION_CONTEXT_WINDOW, Defaults.PREF_PREDICTION_CONTEXT_WINDOW).coerceIn(1, 8)
        val candidates = prefs.getInt(Settings.PREF_PREDICTION_CANDIDATES, Defaults.PREF_PREDICTION_CANDIDATES).coerceIn(1, 8)
        val words = previousWords.filter(String::isNotBlank).map(String::lowercase)
        val data = runCatching { JSONObject(prefs.getString(PREF_NGRAMS, "{}")) }.getOrDefault(JSONObject())
        val matches = mutableMapOf<String, Int>()
        data.keys().forEach { phrase ->
            val parts = phrase.split(' ')
            if (parts.size < 2 || parts.size > window + 1 || parts.last().isBlank()) return@forEach
            val prefix = parts.dropLast(1)
            if (prefix.size <= words.size && words.takeLast(prefix.size) == prefix) {
                val completion = parts.last()
                matches[completion] = (matches[completion] ?: 0) + data.optInt(phrase, 0)
            }
        }
        return matches.entries.sortedByDescending { it.value }.take(candidates).map { it.key }
    }
}

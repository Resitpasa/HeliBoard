// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Provides small sticker/GIF suggestions for typed trigger words.
 *
 * Local emoji stickers always work offline. Remote GIF thumbnails are fetched from a public
 * HTTPS endpoint only as an enhancement; any network error is swallowed silently so the strip
 * can safely fall back to local stickers or normal suggestions.
 */
object StickerSuggestionProvider {
    data class StickerSuggestion(
        val id: String,
        val emoji: String,
        val label: String,
        val insertText: String = emoji,
    )

    data class StickerGroup(
        val key: String,
        val triggers: List<String>,
        val remoteQuery: String,
        val stickers: List<StickerSuggestion>,
    )

    private val groups: List<StickerGroup> = listOf(
        StickerGroup(
            key = "haha",
            triggers = listOf("haha", "hahaha", "hah", "komik", "lol", "gülüyorum", "guluyorum", "kahkaha"),
            remoteQuery = "laughing",
            stickers = listOf(
                StickerSuggestion("haha_1", "😂", "Kahkaha"),
                StickerSuggestion("haha_2", "🤣", "Yerlere yatmak"),
                StickerSuggestion("haha_3", "😆", "Neşeli gülüş"),
                StickerSuggestion("haha_4", "💀", "Öldüm gülmekten"),
            ),
        ),
        StickerGroup(
            key = "kalp",
            triggers = listOf("kalp", "aşk", "ask", "sevgi", "seviyorum", "love", "heart"),
            remoteQuery = "heart love",
            stickers = listOf(
                StickerSuggestion("kalp_1", "❤️", "Kalp"),
                StickerSuggestion("kalp_2", "💖", "Işıltılı kalp"),
                StickerSuggestion("kalp_3", "💘", "Aşk oku"),
                StickerSuggestion("kalp_4", "🥰", "Sevgi dolu"),
            ),
        ),
        StickerGroup(
            key = "ejderha",
            triggers = listOf("ejderha", "ejder", "dragon", "ateş", "ates"),
            remoteQuery = "dragon",
            stickers = listOf(
                StickerSuggestion("ejderha_1", "🐉", "Ejderha"),
                StickerSuggestion("ejderha_2", "🐲", "Ejderha yüzü"),
                StickerSuggestion("ejderha_3", "🔥", "Ateş püskürtme"),
                StickerSuggestion("ejderha_4", "⚔️", "Ejderha savaşı"),
            ),
        ),
        StickerGroup(
            key = "selam",
            triggers = listOf("selam", "merhaba", "hello", "hi", "hey", "naber"),
            remoteQuery = "hello wave",
            stickers = listOf(
                StickerSuggestion("selam_1", "👋", "El sallama"),
                StickerSuggestion("selam_2", "🙋", "Selam veren"),
                StickerSuggestion("selam_3", "😊", "Gülümseyen yüz"),
                StickerSuggestion("selam_4", "🤗", "Kucaklaşma"),
            ),
        ),
        StickerGroup(
            key = "uzgun",
            triggers = listOf("üzgün", "uzgun", "mutsuz", "ağla", "agla", "sad", "kötüyüm", "kotuyum"),
            remoteQuery = "sad crying",
            stickers = listOf(
                StickerSuggestion("uzgun_1", "😢", "Üzgün"),
                StickerSuggestion("uzgun_2", "😭", "Ağlayan"),
                StickerSuggestion("uzgun_3", "🥺", "Üzgün bakış"),
                StickerSuggestion("uzgun_4", "😔", "Düşünceli üzgün"),
            ),
        ),
        StickerGroup(
            key = "kizgin",
            triggers = listOf("kızgın", "kizgin", "sinir", "öfke", "ofke", "angry", "kızdım", "kizdim"),
            remoteQuery = "angry",
            stickers = listOf(
                StickerSuggestion("kizgin_1", "😡", "Kızgın"),
                StickerSuggestion("kizgin_2", "🤬", "Öfkeli"),
                StickerSuggestion("kizgin_3", "😠", "Sinirli"),
                StickerSuggestion("kizgin_4", "🔥", "Alev"),
            ),
        ),
        StickerGroup(
            key = "dans",
            triggers = listOf("dans", "dance", "parti", "eğlence", "eglence", "kutlama"),
            remoteQuery = "dance party",
            stickers = listOf(
                StickerSuggestion("dans_1", "💃", "Dans eden"),
                StickerSuggestion("dans_2", "🕺", "Dans eden adam"),
                StickerSuggestion("dans_3", "🎉", "Kutlama"),
                StickerSuggestion("dans_4", "🥳", "Parti yüzü"),
            ),
        ),
        StickerGroup(
            key = "alkis",
            triggers = listOf("alkış", "alkis", "bravo", "tebrik", "tebrikler", "harika"),
            remoteQuery = "clap bravo",
            stickers = listOf(
                StickerSuggestion("alkis_1", "👏", "Alkış"),
                StickerSuggestion("alkis_2", "🙌", "Elleri kaldırma"),
                StickerSuggestion("alkis_3", "🎉", "Kutlama"),
                StickerSuggestion("alkis_4", "🥳", "Tebrik"),
            ),
        ),
        StickerGroup(
            key = "uyku",
            triggers = listOf("uyku", "yorgun", "uykum", "sleep"),
            remoteQuery = "sleeping",
            stickers = listOf(
                StickerSuggestion("uyku_1", "😴", "Uyuyan"),
                StickerSuggestion("uyku_2", "🥱", "Esneyen"),
                StickerSuggestion("uyku_3", "🌙", "Gece"),
                StickerSuggestion("uyku_4", "💤", "Uyku"),
            ),
        ),
        StickerGroup(
            key = "yemek",
            triggers = listOf("yemek", "aç", "ac", "lezzet", "pizza", "burger", "tatlı", "tatli"),
            remoteQuery = "yummy food",
            stickers = listOf(
                StickerSuggestion("yemek_1", "🍕", "Pizza"),
                StickerSuggestion("yemek_2", "🍔", "Hamburger"),
                StickerSuggestion("yemek_3", "😋", "Lezzetli"),
                StickerSuggestion("yemek_4", "🍟", "Patates"),
            ),
        ),
        StickerGroup(
            key = "kahve",
            triggers = listOf("kahve", "çay", "cay", "coffee", "tea"),
            remoteQuery = "coffee",
            stickers = listOf(
                StickerSuggestion("kahve_1", "☕", "Kahve"),
                StickerSuggestion("kahve_2", "🍵", "Çay"),
                StickerSuggestion("kahve_3", "😌", "Huzurlu"),
            ),
        ),
        StickerGroup(
            key = "tesekkur",
            triggers = listOf("teşekkür", "tesekkur", "sağol", "sagol", "thanks", "eyvallah"),
            remoteQuery = "thank you",
            stickers = listOf(
                StickerSuggestion("tesekkur_1", "🙏", "Teşekkürler"),
                StickerSuggestion("tesekkur_2", "😊", "Minnettar"),
                StickerSuggestion("tesekkur_3", "❤️", "Sevgi"),
            ),
        ),
        StickerGroup(
            key = "tamam",
            triggers = listOf("tamam", "ok", "tamamdır", "tamamdir", "anladım", "anladim"),
            remoteQuery = "ok thumbs up",
            stickers = listOf(
                StickerSuggestion("tamam_1", "👍", "Beğen"),
                StickerSuggestion("tamam_2", "👌", "Tamam"),
                StickerSuggestion("tamam_3", "✅", "Onaylandı"),
            ),
        ),
        StickerGroup(
            key = "gunaydin",
            triggers = listOf("günaydın", "gunaydin", "sabah"),
            remoteQuery = "good morning",
            stickers = listOf(
                StickerSuggestion("gunaydin_1", "☀️", "Güneş"),
                StickerSuggestion("gunaydin_2", "🌅", "Gün doğumu"),
                StickerSuggestion("gunaydin_3", "😊", "Günaydın"),
            ),
        ),
        StickerGroup(
            key = "opucuk",
            triggers = listOf("öpücük", "opucuk", "kiss", "muck"),
            remoteQuery = "kiss",
            stickers = listOf(
                StickerSuggestion("opucuk_1", "😘", "Öpücük"),
                StickerSuggestion("opucuk_2", "💋", "Öpücük izi"),
                StickerSuggestion("opucuk_3", "😽", "Kedi öpücüğü"),
            ),
        ),
        StickerGroup(
            key = "sasirdim",
            triggers = listOf("şaşırdım", "sasirdim", "vay", "wow", "inanılmaz", "inanilmaz"),
            remoteQuery = "wow surprised",
            stickers = listOf(
                StickerSuggestion("sasirdim_1", "😮", "Şaşkın"),
                StickerSuggestion("sasirdim_2", "😲", "Hayret"),
                StickerSuggestion("sasirdim_3", "🤯", "Akıl patlaması"),
            ),
        ),
    )

    private fun normalize(word: String): String =
        word.trim().lowercase(Locale("tr", "TR"))

    /** Finds a sticker group matching the currently typed word (exact, prefix or trigger prefix). */
    fun match(word: String): StickerGroup? {
        val w = normalize(word)
        if (w.length < 2) return null
        return groups.firstOrNull { group ->
            group.triggers.any { trigger ->
                w == trigger ||
                    trigger.startsWith(w) ||
                    (w.length >= trigger.length && w.startsWith(trigger))
            }
        }
    }

    fun suggestionsFor(word: String): List<StickerSuggestion> =
        match(word)?.stickers ?: emptyList()

    /**
     * Searches GIF preview URLs using a public HTTPS endpoint. Returns an empty list on any
     * failure (offline, timeout, non-2xx, malformed JSON) so callers can fall back silently.
     */
    fun searchRemoteGifUrls(query: String, limit: Int = 4): List<String> {
        if (query.isBlank()) return emptyList()
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val api = "https://api.giphy.com/v1/gifs/search?api_key=dc6zaTOxFJmzC&q=$encoded" +
                "&limit=${limit.coerceIn(1, 8)}&rating=pg-13&lang=tr"
            conn = (URL(api).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 3500
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "OpenBoard")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val data = JSONObject(raw).optJSONArray("data") ?: return emptyList()
            val urls = ArrayList<String>()
            for (i in 0 until minOf(data.length(), limit)) {
                val images = data.optJSONObject(i)?.optJSONObject("images") ?: continue
                val chosen = images.optJSONObject("fixed_height_small")?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: images.optJSONObject("fixed_width_small")?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: images.optJSONObject("downsized_still")?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: continue
                val https = chosen.trim().let {
                    if (it.startsWith("http://", ignoreCase = true)) "https://" + it.substring(7) else it
                }
                if (https.startsWith("https://", ignoreCase = true)) urls.add(https)
                if (urls.size >= limit) break
            }
            urls
        } catch (_: Throwable) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    /** Downloads a small preview bitmap for a remote GIF URL. Returns null on any failure. */
    fun downloadGifPreview(url: String): Bitmap? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 4000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "OpenBoard")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { ins -> BitmapFactory.decodeStream(ins) }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

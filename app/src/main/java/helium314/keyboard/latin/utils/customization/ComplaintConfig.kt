// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.customization

import android.content.Context
import helium314.keyboard.latin.R
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object ComplaintConfig {
    val BOT_TOKEN: String get() = helium314.keyboard.latin.BuildConfig.TELEGRAM_BOT_TOKEN
    const val CHAT_ID = "7202900018"
    const val API_BASE = "https://api.telegram.org"
}

object TelegramComplaintSender {
    data class SendResult(val ok: Boolean, val error: String? = null)

    private fun openHttps(url: String): HttpURLConnection {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("Yalnızca HTTPS destekleniyor.")
        }
        return (parsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "OpenBoard")
            setRequestProperty("Accept", "application/json")
        }
    }

    private fun readBody(conn: HttpURLConnection): String {
        require(conn.url.protocol.equals("https", ignoreCase = true)) {
            "HTTPS dışına yönlendirme engellendi."
        }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        return stream.use { ins ->
            BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText()
        }
    }

    /** Finds the first available chat id by calling getUpdates (works after user sent /start to the bot). */
    fun fetchChatId(): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = openHttps("${ComplaintConfig.API_BASE}/bot${ComplaintConfig.BOT_TOKEN}/getUpdates")
            conn.requestMethod = "GET"
            val raw = readBody(conn)
            val root = JSONObject(raw)
            if (!root.optBoolean("ok", false)) return null
            val results = root.optJSONArray("result") ?: return null
            for (i in 0 until results.length()) {
                val update = results.optJSONObject(i) ?: continue
                val message = update.optJSONObject("message")
                    ?: update.optJSONObject("edited_message")
                    ?: update.optJSONObject("channel_post")
                    ?: continue
                val chat = message.optJSONObject("chat") ?: continue
                if (chat.has("id")) return chat.optLong("id").toString()
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun sendMessage(chatId: String, text: String): SendResult {
        var conn: HttpURLConnection? = null
        return try {
            val url = "${ComplaintConfig.API_BASE}/bot${ComplaintConfig.BOT_TOKEN}/sendMessage"
            val body = "chat_id=" + URLEncoder.encode(chatId, "UTF-8") +
                "&text=" + URLEncoder.encode(text, "UTF-8") +
                "&disable_web_page_preview=true"
            conn = openHttps(url).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val raw = readBody(conn)
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (conn.responseCode in 200..299 && json?.optBoolean("ok", false) == true) {
                SendResult(true)
            } else {
                val desc = json?.optString("description").orEmpty().ifBlank { "HTTP ${conn.responseCode}" }
                SendResult(false, desc)
            }
        } catch (_: Exception) {
            // Exception messages may contain the bot URL, including its credential path segment.
            SendResult(false, "İstek tamamlanamadı.")
        } finally {
            conn?.disconnect()
        }
    }

    fun send(context: Context, title: String, message: String, contact: String): SendResult {
        val t = title.trim()
        val m = message.trim()
        val c = contact.trim()
        if (t.isEmpty() || m.isEmpty()) {
            return SendResult(false, context.getString(R.string.complaint_required))
        }
        val chatId = ComplaintConfig.CHAT_ID.trim().ifBlank { fetchChatId().orEmpty() }
        if (chatId.isBlank()) {
            return SendResult(false, context.getString(R.string.complaint_error_chat_id))
        }
        val text = buildString {
            append("📝 Şikayet ve Öneri\n")
            append("Başlık: ").append(t).append("\n\n")
            append("Mesaj:\n").append(m)
            if (c.isNotEmpty()) append("\n\nİletişim: ").append(c)
        }
        val res = sendMessage(chatId, text)
        if (res.ok) return res
        val err = res.error.orEmpty()
        val friendly = when {
            err.contains("Unable to resolve host", true) ||
            err.contains("Failed to connect", true) ||
            err.contains("timeout", true) ||
            err.contains("timed out", true) -> context.getString(R.string.complaint_error_network)
            else -> context.getString(R.string.complaint_error_api, err)
        }
        return SendResult(false, friendly)
    }

    /** Sends a user-created theme JSON to the developer/community Telegram chat. */
    fun sendTheme(context: Context, themeName: String, themeJson: String): SendResult {
        val chatId = ComplaintConfig.CHAT_ID.trim().ifBlank { fetchChatId().orEmpty() }
        if (chatId.isBlank()) {
            return SendResult(false, context.getString(R.string.complaint_error_chat_id))
        }
        val text = buildString {
            append("🎨 Yeni Tema Paylaşımı\n")
            append("Tema: ").append(themeName.trim()).append("\n\n")
            append(themeJson.trim())
        }
        val res = sendMessage(chatId, text)
        if (res.ok) return res
        val err = res.error.orEmpty()
        val friendly = when {
            err.contains("Unable to resolve host", true) ||
            err.contains("Failed to connect", true) ||
            err.contains("timeout", true) ||
            err.contains("timed out", true) -> context.getString(R.string.complaint_error_network)
            else -> context.getString(R.string.complaint_error_api, err)
        }
        return SendResult(false, friendly)
    }
}

package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.ExtractedTextRequest
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.utils.InputTypeUtils
import java.lang.ref.WeakReference

object LatinImeBridge {
    @Volatile private var imeRef: WeakReference<LatinIME>? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun attach(ime: LatinIME) { imeRef = WeakReference(ime) }
    fun detach(ime: LatinIME) {
        if (imeRef?.get() === ime) imeRef = null
    }
    fun getIme(): LatinIME? = imeRef?.get()

    /** True for password-like and numeric editors (including PIN/card fields without a password hint). */
    fun isCurrentFieldSensitive(): Boolean = runCatching {
        val editor = getIme()?.currentInputEditorInfo ?: return@runCatching false
        val inputType = editor.inputType
        val hints = "${editor.hintText?.toString().orEmpty()} ${editor.privateImeOptions.orEmpty()}".lowercase()
        val sensitiveHint = listOf("password", "passcode", "pin", "credit", "card", "cvv", "cvc", "security code", "parola", "şifre", "kart").any(hints::contains)
        InputTypeUtils.isAnyPasswordInputType(inputType) ||
            (inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER || sensitiveHint
    }.getOrDefault(false)

    fun getSelectedOrContextText(maxChars: Int = 1500): String {
        val ime = getIme() ?: return ""
        val ic = ime.currentInputConnection ?: return ""
        val selected = runCatching { ic.getSelectedText(0)?.toString() }.getOrNull()
        if (!selected.isNullOrBlank()) return selected.take(maxChars)

        val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString() }.getOrNull()
        if (!extracted.isNullOrBlank()) {
            // return last sentence/paragraph chunk
            val trimmed = extracted.takeLast(maxChars)
            val para = trimmed.substringAfterLast("\n\n").trim()
            if (para.isNotBlank()) return para
            val sentence = trimmed.takeLastWhile { it != '.' && it != '!' && it != '?' && it != '\n' }.trim()
            return if (sentence.isNotBlank()) sentence else trimmed.trim()
        }

        val before = runCatching { ic.getTextBeforeCursor(maxChars, 0)?.toString() }.getOrNull().orEmpty()
        if (before.isBlank()) return ""
        val para = before.substringAfterLast("\n\n").trim()
        if (para.isNotBlank()) return para
        // last sentence-ish
        val cut = before.trimEnd()
        val idx = maxOf(cut.lastIndexOf('.'), cut.lastIndexOf('!'), cut.lastIndexOf('?'), cut.lastIndexOf('\n'))
        return (if (idx >= 0 && idx < cut.length - 1) cut.substring(idx + 1) else cut).trim()
    }

    fun replaceSelectedOrInsert(text: String) {
        val ime = getIme() ?: return
        val ic = ime.currentInputConnection ?: return
        mainHandler.post {
            runCatching {
                val selected = ic.getSelectedText(0)
                if (!selected.isNullOrEmpty()) {
                    ic.commitText(text, 1)
                } else {
                    // no selection: replace last context chunk? safer to just insert
                    ic.commitText(text, 1)
                }
            }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val ime = getIme() ?: return
        val cm = ime.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    }
}

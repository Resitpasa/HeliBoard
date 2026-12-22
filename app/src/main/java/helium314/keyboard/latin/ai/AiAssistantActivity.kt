package helium314.keyboard.latin.ai

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.customization.LatinImeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException

class AiAssistantActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (LatinImeBridge.isCurrentFieldSensitive()) {
            Toast.makeText(this, "Gizlilik için parola veya PIN alanında Yapay Zekâ kullanılamaz.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val input = LatinImeBridge.getSelectedOrContextText()
        setContent {
            Theme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AiPanel(
                        initialInput = input,
                        onClose = { finish() }
                    )
                }
            }
        }
    }
}

private enum class AiAction(val labelRes: Int, val prompt: String) {
    PROOFREAD(R.string.ai_action_proofread, "Proofread and correct the following text. Keep meaning and language. Return only the corrected text."),
    SUMMARIZE(R.string.ai_action_summarize, "Summarize the following text clearly and concisely. Return only the summary."),
    TONE(R.string.ai_action_tone, "Rewrite the following text in a more professional and friendly tone. Return only the rewritten text."),
    TRANSLATE(R.string.ai_action_translate, "Translate the following text to English. If it is already English, translate to Turkish. Return only the translation."),
    CUSTOM(R.string.ai_action_custom, "")
}

@Composable
private fun AiPanel(initialInput: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { DeviceProtectedUtils.getSharedPreferences(context) }
    var inputText by remember { mutableStateOf(initialInput) }
    var customPrompt by remember { mutableStateOf(prefs.getString(Settings.PREF_AI_SYSTEM_PROMPT, Defaults.PREF_AI_SYSTEM_PROMPT) ?: "") }
    var selectedAction by remember { mutableStateOf(AiAction.PROOFREAD) }
    var output by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var coolingDown by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun runAction() {
        if (loading || coolingDown) return
        if (LatinImeBridge.isCurrentFieldSensitive()) {
            error = "Gizlilik için parola veya PIN alanında ağ isteği gönderilmedi."
            return
        }
        val action = selectedAction
        val prompt = if (action == AiAction.CUSTOM) customPrompt.ifBlank { "Aşağıdaki metni iyileştir." } else action.prompt
        loading = true
        error = null
        activeJob = scope.launch {
            try {
                val res = if (action == AiAction.TRANSLATE) {
                    val translated = LiveTranslationManager.translate(context, inputText)
                    val replace = prefs.getBoolean(Settings.PREF_TRANSLATION_REPLACE_MODE, Defaults.PREF_TRANSLATION_REPLACE_MODE)
                    AiAssistantClient.Result(true, if (replace) translated else "$inputText\n$translated", null)
                } else AiAssistantClient.run(context, prompt, inputText)
                if (res.ok) output = res.text else error = res.error ?: context.getString(R.string.ai_error_generic)
            } catch (cancel: CancellationException) {
                error = "İstek iptal edildi."
            } catch (exception: Exception) {
                error = "Ağ isteği başarısız: ${exception.message ?: "bilinmeyen hata"}"
            } finally {
                loading = false
                activeJob = null
                coolingDown = true
                scope.launch { delay(1_500); coolingDown = false }
            }
        }
        loading = true
    }

    LaunchedEffect(Unit) {
        if (inputText.isBlank()) error = context.getString(R.string.ai_input_empty)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.ai_settings_title), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = { Text(stringResource(R.string.ai_input_label)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 6
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ActionChip(stringResource(R.string.ai_action_proofread), selectedAction == AiAction.PROOFREAD) { selectedAction = AiAction.PROOFREAD }
            ActionChip(stringResource(R.string.ai_action_summarize), selectedAction == AiAction.SUMMARIZE) { selectedAction = AiAction.SUMMARIZE }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ActionChip(stringResource(R.string.ai_action_tone), selectedAction == AiAction.TONE) { selectedAction = AiAction.TONE }
            ActionChip(stringResource(R.string.ai_action_translate), selectedAction == AiAction.TRANSLATE) { selectedAction = AiAction.TRANSLATE }
            ActionChip(stringResource(R.string.ai_action_custom), selectedAction == AiAction.CUSTOM) { selectedAction = AiAction.CUSTOM }
        }
        if (selectedAction == AiAction.CUSTOM) {
            OutlinedTextField(
                value = customPrompt,
                onValueChange = { customPrompt = it },
                label = { Text(stringResource(R.string.ai_action_custom)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { runAction() }, enabled = !loading && !coolingDown && inputText.isNotBlank()) {
                Text(if (loading) stringResource(R.string.ai_processing) else if (coolingDown) "Kısa süre bekleyin…" else if (output.isBlank()) stringResource(R.string.ai_run) else stringResource(R.string.ai_regenerate))
            }
            OutlinedButton(onClick = onClose) { Text(stringResource(R.string.ai_cancel)) }
        }
        if (loading) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator()
                Text(stringResource(R.string.ai_processing))
            }
            OutlinedButton(onClick = { activeJob?.cancel() }) { Text("İsteği İptal Et") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (output.isNotBlank()) {
            Text(stringResource(R.string.ai_preview), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = output,
                onValueChange = { output = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 10
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    LatinImeBridge.replaceSelectedOrInsert(output)
                    onClose()
                }) { Text(stringResource(R.string.ai_apply)) }
                OutlinedButton(onClick = {
                    LatinImeBridge.copyToClipboard(context.getString(R.string.ai_preview), output)
                    Toast.makeText(context, context.getString(R.string.ai_copied), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.ai_copy)) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ActionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick) { Text(label) }
    else OutlinedButton(onClick = onClick) { Text(label) }
}

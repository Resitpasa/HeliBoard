package helium314.keyboard.latin.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.LatinImeBridge
import helium314.keyboard.latin.utils.customization.MacroAction
import helium314.keyboard.latin.utils.customization.MacroActionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MacroPaletteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Theme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    var macros by remember { mutableStateOf(CustomizationManager.getMacros(this)) }
                    var name by remember { mutableStateOf("") }
                    var value by remember { mutableStateOf("") }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.macro_title), style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.macro_name)) }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(stringResource(R.string.macro_template)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                if (name.isNotBlank() && value.isNotBlank()) {
                                    val m = MacroAction(CustomizationManager.newMacroId(), name.trim(), MacroActionType.TEXT, value)
                                    CustomizationManager.addOrUpdateMacro(this@MacroPaletteActivity, m)
                                    macros = CustomizationManager.getMacros(this@MacroPaletteActivity)
                                    name = ""; value = ""
                                }
                            }) { Text(stringResource(R.string.macro_add)) }
                            OutlinedButton(onClick = { finish() }) { Text(stringResource(R.string.macro_close)) }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(macros, key = { it.id }) { macro ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            LatinImeBridge.replaceSelectedOrInsert(expandTemplate(macro.value))
                                            finish()
                                        }
                                        .padding(8.dp)
                                ) {
                                    Text(macro.name, style = MaterialTheme.typography.titleMedium)
                                    Text(macro.value, style = MaterialTheme.typography.bodySmall)
                                    Row {
                                        OutlinedButton(onClick = {
                                            CustomizationManager.deleteMacro(this@MacroPaletteActivity, macro.id)
                                            macros = CustomizationManager.getMacros(this@MacroPaletteActivity)
                                        }) { Text(stringResource(R.string.macro_delete)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun expandTemplate(template: String): String {
        val now = Date()
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now)
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val datetime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(now)
        val clipboard = runCatching {
            val cm = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        }.getOrDefault("")
        return template
            .replace("{date}", date)
            .replace("{time}", time)
            .replace("{datetime}", datetime)
            .replace("{clipboard}", clipboard)
    }
}

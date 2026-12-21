// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.customization.TelegramComplaintSender
import helium314.keyboard.settings.SearchSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ComplaintScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.complaint_screen_title),
        settings = emptyList<Any?>(),
        content = {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.complaint_title_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !sending
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text(stringResource(R.string.complaint_message_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5,
                    enabled = !sending
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it },
                    label = { Text(stringResource(R.string.complaint_contact_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !sending
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (sending) return@Button
                        if (title.isBlank() || message.isBlank()) {
                            val msg = context.getString(R.string.complaint_required)
                            status = msg
                            statusIsError = true
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        scope.launch {
                            sending = true
                            status = context.getString(R.string.complaint_sending)
                            statusIsError = false
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    TelegramComplaintSender.send(context, title, message, contact)
                                }
                            }.getOrNull()
                            sending = false
                            if (result?.ok == true) {
                                val msg = context.getString(R.string.complaint_sent)
                                status = msg
                                statusIsError = false
                                title = ""
                                message = ""
                                contact = ""
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            } else {
                                val err = result?.error ?: context.getString(R.string.complaint_error_network)
                                val msg = context.getString(R.string.complaint_error_generic, err)
                                status = msg
                                statusIsError = true
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = !sending,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (sending) stringResource(R.string.complaint_sending)
                        else stringResource(R.string.complaint_send)
                    )
                }
                if (!status.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        status.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    )
}

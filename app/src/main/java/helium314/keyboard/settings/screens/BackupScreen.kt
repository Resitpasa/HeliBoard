// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.backup.BackupCryptoException
import helium314.keyboard.latin.utils.backup.EncryptedBackupCrypto
import helium314.keyboard.latin.utils.backup.EncryptedBackupManager
import helium314.keyboard.latin.utils.backup.PasswordStrength
import helium314.keyboard.latin.utils.backup.RestoreSummary
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCreatePassword by remember { mutableStateOf<String?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var restoreSummary by remember { mutableStateOf<RestoreSummary?>(null) }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val pwd = pendingCreatePassword
        pendingCreatePassword = null
        if (uri == null || pwd.isNullOrEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val out = ctx.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open output stream")
                EncryptedBackupManager.exportToStream(ctx, out, pwd.toCharArray())
            }.onSuccess { summary ->
                Toast.makeText(
                    ctx,
                    ctx.getString(
                        R.string.encrypted_backup_created_summary,
                        summary.restoredThemes,
                        summary.restoredWords,
                        summary.restoredMacros,
                    ),
                    Toast.LENGTH_LONG,
                ).show()
            }.onFailure { err ->
                errorMessage = ctx.getString(R.string.encrypted_backup_error, err.message ?: "unknown")
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        pendingRestoreUri = uri
        showRestoreDialog = true
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_backup),
        settings = listOf(
            SettingsWithoutKey.BACKUP_CREATE_ENCRYPTED,
            SettingsWithoutKey.BACKUP_RESTORE_ENCRYPTED,
        ),
    )

    if (showCreateDialog) {
        CreatePasswordDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { password ->
                showCreateDialog = false
                pendingCreatePassword = password
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_TITLE, "OpenBoard_Backup_$date.obbackup")
                }
                createLauncher.launch(intent)
            },
        )
    }

    if (showRestoreDialog && pendingRestoreUri != null) {
        RestorePasswordDialog(
            onDismiss = {
                showRestoreDialog = false
                pendingRestoreUri = null
            },
            onConfirm = { password ->
                val uri = pendingRestoreUri
                showRestoreDialog = false
                pendingRestoreUri = null
                if (uri == null) return@RestorePasswordDialog
                scope.launch {
                    runCatching {
                        val ins = ctx.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Could not open input stream")
                        EncryptedBackupManager.importFromStream(ctx, ins, password.toCharArray())
                    }.onSuccess { summary ->
                        restoreSummary = summary
                        (ctx as? SettingsActivity)?.prefChanged()
                    }.onFailure { err ->
                        errorMessage = when (err) {
                            is BackupCryptoException.WrongPasswordOrCorruptedException ->
                                ctx.getString(R.string.encrypted_backup_wrong_password)
                            is BackupCryptoException.UnsupportedVersionException ->
                                ctx.getString(R.string.encrypted_backup_unsupported_version, err.foundVersion)
                            is BackupCryptoException.InvalidFormatException ->
                                ctx.getString(R.string.encrypted_backup_corrupted)
                            else -> ctx.getString(R.string.encrypted_backup_error, err.message ?: "unknown")
                        }
                    }
                }
            },
        )
    }

    if (restoreSummary != null) {
        val s = restoreSummary!!
        InfoDialog(
            stringResource(
                R.string.encrypted_backup_restore_result_summary,
                s.restoredThemes,
                s.restoredWords,
                s.restoredMacros,
                s.restoredPreferences,
            )
        ) { restoreSummary = null }
    }

    if (errorMessage != null) {
        InfoDialog(errorMessage!!) { errorMessage = null }
    }

    // Wire actions via static callbacks held by the screen instance when rendered inside SettingsContainer
    BackupScreenActions.onCreateClick = { showCreateDialog = true }
    BackupScreenActions.onRestoreClick = {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        openLauncher.launch(intent)
    }
}

private object BackupScreenActions {
    var onCreateClick: (() -> Unit)? = null
    var onRestoreClick: (() -> Unit)? = null
}

fun createBackupSettings(context: android.content.Context) = listOf(
    Setting(
        context,
        SettingsWithoutKey.BACKUP_CREATE_ENCRYPTED,
        R.string.encrypted_backup_create_title,
        R.string.encrypted_backup_create_summary,
    ) {
        Preference(
            name = it.title,
            description = it.description,
            onClick = { BackupScreenActions.onCreateClick?.invoke() },
        )
    },
    Setting(
        context,
        SettingsWithoutKey.BACKUP_RESTORE_ENCRYPTED,
        R.string.encrypted_backup_restore_title,
        R.string.encrypted_backup_restore_summary,
    ) {
        Preference(
            name = it.title,
            description = it.description,
            onClick = { BackupScreenActions.onRestoreClick?.invoke() },
        )
    },
)

@Composable
private fun CreatePasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val strength = remember(password) { EncryptedBackupCrypto.evaluatePasswordStrength(password.toCharArray()) }
    val mismatch = confirm.isNotEmpty() && password != confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.encrypted_backup_create_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.encrypted_backup_scope_note),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.encrypted_backup_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (password.isNotEmpty()) {
                    val (labelRes, color) = when (strength) {
                        PasswordStrength.WEAK -> R.string.encrypted_backup_password_weak to MaterialTheme.colorScheme.error
                        PasswordStrength.MEDIUM -> R.string.encrypted_backup_password_medium to MaterialTheme.colorScheme.tertiary
                        PasswordStrength.STRONG -> R.string.encrypted_backup_password_strong to MaterialTheme.colorScheme.primary
                    }
                    Text(
                        text = stringResource(labelRes),
                        color = color,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.encrypted_backup_password_confirm_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    isError = mismatch,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mismatch) {
                    Text(
                        text = stringResource(R.string.encrypted_backup_password_mismatch),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty() && password == confirm,
            ) {
                Text(stringResource(R.string.button_backup))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun RestorePasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.encrypted_backup_restore_title)) },
        text = {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.encrypted_backup_password_label)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty(),
            ) {
                Text(stringResource(R.string.button_restore))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

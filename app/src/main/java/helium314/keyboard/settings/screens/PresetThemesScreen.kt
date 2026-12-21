// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.customization.PresetTheme
import helium314.keyboard.latin.utils.customization.PresetThemeRepository
import helium314.keyboard.settings.SearchSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PresetThemesScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var themes by remember { mutableStateOf<List<PresetTheme>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var applyingId by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        loading = true
        loadError = null
        runCatching {
            withContext(Dispatchers.IO) { PresetThemeRepository.fetchThemes() }
        }.onSuccess {
            themes = it
            loading = false
        }.onFailure {
            loadError = PresetThemeRepository.friendlyError(context, it)
            loading = false
        }
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.preset_themes_title),
        settings = emptyList<Any?>(),
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (loading) {
                    Text(stringResource(R.string.preset_themes_loading), style = MaterialTheme.typography.bodyMedium)
                } else if (loadError != null) {
                    Text(
                        stringResource(R.string.preset_themes_load_error, loadError.orEmpty()),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { reloadKey++ }) {
                        Text("Yeniden Dene")
                    }
                } else if (themes.isEmpty()) {
                    Text(stringResource(R.string.preset_themes_empty), style = MaterialTheme.typography.bodyMedium)
                } else {
                    themes.forEach { theme ->
                        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                ThemePreviewCardImage(theme)
                                Spacer(Modifier.height(10.dp))
                                Text(theme.name, style = MaterialTheme.typography.titleMedium)
                                if (theme.description.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(theme.description, style = MaterialTheme.typography.bodySmall)
                                }
                                Spacer(Modifier.height(10.dp))
                                val isApplying = applyingId == theme.id
                                Button(
                                    onClick = {
                                        if (applyingId != null) return@Button
                                        scope.launch {
                                            applyingId = theme.id
                                            status = context.getString(R.string.preset_themes_applying)
                                            val res = runCatching { PresetThemeRepository.applyTheme(context, theme) }
                                            applyingId = null
                                            res.onSuccess {
                                                val msg = context.getString(R.string.preset_themes_applied, theme.name)
                                                status = msg
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }.onFailure { err ->
                                                val friendly = PresetThemeRepository.friendlyError(context, err)
                                                val msg = context.getString(R.string.preset_themes_apply_error, friendly)
                                                status = msg
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    enabled = applyingId == null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (isApplying) stringResource(R.string.preset_themes_applying)
                                        else stringResource(R.string.preset_themes_apply)
                                    )
                                }
                            }
                        }
                    }
                }
                if (!status.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(status.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    )
}

@Composable
private fun ThemePreviewCardImage(theme: PresetTheme) {
    val fallbackBrush = remember(theme.id, theme.colors) {
        val bg = composeColor(theme.colors["background"], Color(0xFF1B1D2A))
        val accent = composeColor(theme.colors["accent"], Color(0xFF8A6BFF))
        val keys = composeColor(theme.colors["keys"], Color(0xFF343850))
        Brush.linearGradient(listOf(bg, keys, accent))
    }
    var bitmap by remember(theme.id) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(theme.id) { mutableStateOf(false) }

    LaunchedEffect(theme.id, theme.previewUrl) {
        bitmap = null
        failed = false
        if (theme.previewUrl.isBlank()) {
            failed = true
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = PresetThemeRepository.downloadPreviewBytes(theme.previewUrl)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        if (loaded != null) bitmap = loaded else failed = true
    }

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(shape)
            .background(fallbackBrush),
        contentAlignment = Alignment.Center
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img.asImageBitmap(),
                contentDescription = theme.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(150.dp)
            )
        } else if (!failed) {
            Text(
                "Önizleme yükleniyor…",
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            // Renkli placeholder: tema paletinden gradient zaten arka planda.
            Text(
                theme.name,
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

private fun composeColor(value: String?, fallback: Color): Color {
    if (value.isNullOrBlank()) return fallback
    return runCatching { Color(android.graphics.Color.parseColor(value.trim())) }.getOrDefault(fallback)
}

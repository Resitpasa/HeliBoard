// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.customization.PresetTheme
import helium314.keyboard.latin.utils.customization.PresetThemeRepository
import helium314.keyboard.latin.utils.customization.TelegramComplaintSender
import helium314.keyboard.latin.utils.customization.ThemeReview
import helium314.keyboard.latin.utils.customization.ThemeStats
import helium314.keyboard.settings.SearchSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ThemeBadges(val weeklyId: String?, val trendId: String?)

@Composable
fun PresetThemesScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var themes by remember { mutableStateOf<List<PresetTheme>>(emptyList()) }
    var privateThemes by remember { mutableStateOf<List<PresetTheme>>(emptyList()) }
    var communityThemes by remember { mutableStateOf<List<PresetTheme>>(emptyList()) }
    var stats by remember { mutableStateOf<Map<String, ThemeStats>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var applyingId by remember { mutableStateOf<String?>(null) }
    var sendingId by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createForCommunity by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(PresetThemeRepository.CATEGORY_ALL) }
    var sortMode by rememberSaveable { mutableStateOf("popular") }
    var qrTheme by remember { mutableStateOf<PresetTheme?>(null) }
    var qrLink by remember { mutableStateOf("") }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrBusy by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()

    fun reloadLocalData() {
        scope.launch(Dispatchers.IO) {
            val local = PresetThemeRepository.loadCustomThemes(context)
            val localStats = PresetThemeRepository.loadThemeStats(context)
            withContext(Dispatchers.Main) {
                privateThemes = local.filterNot { it.community }
                communityThemes = local.filter { it.community }
                stats = localStats
            }
        }
    }

    fun importThemePayload(raw: String, sourceLabel: String) {
        if (importing) return
        scope.launch {
            importing = true
            val res = runCatching {
                val theme = PresetThemeRepository.importThemeFromPayload(raw)
                PresetThemeRepository.saveCustomTheme(context, theme)
                theme
            }
            importing = false
            res.onSuccess { theme ->
                importInput = ""
                reloadLocalData()
                val msg = "$sourceLabel ile \"${theme.name}\" teması içe aktarıldı."
                status = msg
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                val msg = "Tema içe aktarılamadı: ${PresetThemeRepository.friendlyError(context, err)}"
                status = msg
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun showQrForTheme(theme: PresetTheme) {
        if (qrBusy) return
        scope.launch {
            qrBusy = true
            status = "QR kod hazırlanıyor…"
            val res = runCatching {
                withContext(Dispatchers.Default) {
                    val link = PresetThemeRepository.buildThemeLink(theme)
                    val bitmap = BarcodeEncoder().encodeBitmap(link, BarcodeFormat.QR_CODE, 720, 720)
                    link to bitmap
                }
            }
            qrBusy = false
            res.onSuccess { (link, bitmap) ->
                qrTheme = theme
                qrLink = link
                qrBitmap = bitmap
                status = "\"${theme.name}\" için QR kod hazırlandı."
            }.onFailure { err ->
                val msg = "QR kod oluşturulamadı: ${PresetThemeRepository.friendlyError(context, err)}"
                status = msg
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    val scanOptions = remember(context) {
        ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Tema QR kodunu okutun")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
    }

    val qrScanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents.isNullOrBlank()) {
            status = "QR kod tarama iptal edildi."
        } else {
            importThemePayload(contents, "QR kod")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            qrScanner.launch(scanOptions)
        } else {
            val msg = "Kamera izni verilmedi; QR kod taranamadı."
            status = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    fun startQrScan() {
        if (importing) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            qrScanner.launch(scanOptions)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(reloadKey) {
        reloadLocalData()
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

    LaunchedEffect(lifecycleState) {
        if (lifecycleState == Lifecycle.State.RESUMED) reloadLocalData()
    }

    val allThemes = themes + privateThemes + communityThemes
    val badges = remember(allThemes, stats) { computeBadges(allThemes, stats) }

    fun badgeFor(themeId: String): String? = when (themeId) {
        badges.weeklyId -> "Haftanın Teması"
        badges.trendId -> "Trend"
        else -> null
    }

    fun sortedByBadge(list: List<PresetTheme>): List<PresetTheme> =
        list.sortedWith(
            compareByDescending<PresetTheme> { it.id == badges.weeklyId }
                .thenByDescending { it.id == badges.trendId }
        )

    fun applyThemeWithFeedback(theme: PresetTheme) {
        if (applyingId != null) return
        scope.launch {
            applyingId = theme.id
            status = context.getString(R.string.preset_themes_applying)
            val res = runCatching { PresetThemeRepository.applyTheme(context, theme) }
            applyingId = null
            stats = PresetThemeRepository.loadThemeStats(context)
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
    }

    val categoryOptions = listOf(
        PresetThemeRepository.CATEGORY_ALL to "Tümü",
        PresetThemeRepository.CATEGORY_ANIME to "Anime",
        PresetThemeRepository.CATEGORY_NATURE to "Doğa",
        PresetThemeRepository.CATEGORY_NEON to "Neon",
        PresetThemeRepository.CATEGORY_MINIMAL to "Minimal",
        PresetThemeRepository.CATEGORY_DARK to "Karanlık",
        PresetThemeRepository.CATEGORY_CUSTOM to "Özel",
    )
    val sortOptions = listOf(
        "popular" to "Popüler",
        "downloads" to "Çok İndirilen",
        "new" to "Yeni",
    )

    fun matchesFilters(theme: PresetTheme): Boolean {
        val cat = PresetThemeRepository.categoryOf(theme)
        if (selectedCategory != PresetThemeRepository.CATEGORY_ALL && cat != selectedCategory) return false
        val query = searchQuery.trim().lowercase()
        if (query.isEmpty()) return true
        val haystack = buildString {
            append(theme.name).append(' ')
            append(theme.description).append(' ')
            append(PresetThemeRepository.categoryLabel(cat)).append(' ')
            append(theme.id)
        }.lowercase()
        return query.split(Regex("\\s+")).filter { it.isNotBlank() }.all { haystack.contains(it) }
    }

    fun newnessScore(theme: PresetTheme): Long {
        val ts = Regex("(\\d{10,})").find(theme.id)?.groupValues?.get(1)?.toLongOrNull()
        if (ts != null) return ts
        val index = themes.indexOfFirst { it.id == theme.id }
        return if (index >= 0) (themes.size - index).toLong() else 0L
    }

    fun sortedForDisplay(list: List<PresetTheme>): List<PresetTheme> {
        val filtered = list.filter { matchesFilters(it) }
        val sorted = when (sortMode) {
            "downloads" -> filtered.sortedWith(
                compareByDescending<PresetTheme> {
                    PresetThemeRepository.mergedStats(it, stats[it.id]).downloads
                }.thenByDescending {
                    PresetThemeRepository.mergedStats(it, stats[it.id]).averageRating
                }.thenBy { it.name }
            )
            "new" -> filtered.sortedWith(
                compareByDescending<PresetTheme> { newnessScore(it) }.thenBy { it.name }
            )
            else -> filtered.sortedWith(
                compareByDescending<PresetTheme> {
                    val s = PresetThemeRepository.mergedStats(it, stats[it.id])
                    s.downloads * 2.0 + s.averageRating * kotlin.math.ln(s.ratingCount + 1.0) * 10.0
                }.thenByDescending {
                    PresetThemeRepository.mergedStats(it, stats[it.id]).averageRating
                }.thenBy { it.name }
            )
        }
        return sortedByBadge(sorted)
    }

    val filteredPrivateThemes = sortedForDisplay(privateThemes)
    val filteredCommunityThemes = sortedForDisplay(communityThemes)
    val filteredRemoteThemes = sortedForDisplay(themes)
    val filtersActive = searchQuery.isNotBlank() || selectedCategory != PresetThemeRepository.CATEGORY_ALL

    if (qrTheme != null && qrBitmap != null) {
        val themeForQr = qrTheme!!
        val bmp = qrBitmap!!
        AlertDialog(
            onDismissRequest = { qrTheme = null; qrBitmap = null; qrLink = "" },
            title = { Text("Tema QR Kodu") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "\"${themeForQr.name}\" temasını paylaşmak için QR kodu okutun.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Tema QR kodu",
                        modifier = Modifier
                            .size(260.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "QR kod, openboard://theme/... bağlantısını içerir. Uygulamanın Hazır Temalar ekranındaki \"QR Kod Tara\" ile okutulabilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Tema bağlantısı", qrLink))
                                status = "Tema bağlantısı kopyalandı."
                                Toast.makeText(context, status, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bağlantıyı Kopyala", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, themeForQr.name)
                                    putExtra(Intent.EXTRA_TEXT, qrLink)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(send, "Tema bağlantısını paylaş")
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bağlantıyı Paylaş", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { qrTheme = null; qrBitmap = null; qrLink = "" }) {
                    Text("Kapat")
                }
            }
        )
    }

    if (showCreateDialog) {
        CreateCustomThemeDialog(
            initialCommunityShare = createForCommunity,
            onDismiss = { showCreateDialog = false },
            onSaveAndApply = { name, colors, imageFile, shareToCommunity ->
                scope.launch {
                    var theme = PresetThemeRepository.createCustomTheme(name, colors, imageFile)
                    PresetThemeRepository.saveCustomTheme(context, theme)
                    if (shareToCommunity) {
                        theme = PresetThemeRepository.markThemeCommunity(context, theme)
                        val jsonText = PresetThemeRepository.themeToJson(theme, shareable = true)
                        val sendResult = withContext(Dispatchers.IO) {
                            TelegramComplaintSender.sendTheme(context, theme.name, jsonText)
                        }
                        status = if (sendResult.ok) {
                            "Tema topluluk galerisine eklendi ve gönderildi."
                        } else {
                            "Tema yerel topluluk galerisine eklendi. Gönderim hatası: ${sendResult.error.orEmpty()}"
                        }
                    }
                    reloadLocalData()
                    showCreateDialog = false
                    applyThemeWithFeedback(theme)
                    val msg = context.getString(R.string.custom_theme_saved_applied, theme.name)
                    status = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.preset_themes_title),
        settings = emptyList<Any?>(),
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Button(
                    onClick = {
                        createForCommunity = false
                        showCreateDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.custom_theme_create_button))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            createForCommunity = true
                            showCreateDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Topluluğa Tema Yükle", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { startQrScan() },
                        enabled = !importing && !qrBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("QR Kod Tara", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(12.dp))

                // --- Search, category filter and sorting ---
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Temalarda ara") },
                    placeholder = { Text("Tema adı, açıklama veya kategori") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Kategori",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categoryOptions.forEach { (key, label) ->
                        val selected = selectedCategory == key
                        if (selected) {
                            Button(onClick = { selectedCategory = key }) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            OutlinedButton(onClick = { selectedCategory = key }) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sıralama",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sortOptions.forEach { (key, label) ->
                        val selected = sortMode == key
                        if (selected) {
                            Button(onClick = { sortMode = key }) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            OutlinedButton(onClick = { sortMode = key }) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                if (filtersActive) {
                    Text(
                        "Filtre etkin: ${categoryOptions.firstOrNull { it.first == selectedCategory }?.second ?: "Tümü"}" +
                            (if (searchQuery.isNotBlank()) " • Arama: \"${searchQuery.trim()}\"" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))

                // --- URL / JSON / link import ---
                Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            stringResource(R.string.custom_theme_import_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "HTTPS adresi, tema JSON'u, openboard://theme/... bağlantısı veya QR kod içeriği yapıştırın.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = importInput,
                            onValueChange = { importInput = it },
                            label = { Text(stringResource(R.string.custom_theme_import_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 5,
                            enabled = !importing
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { importThemePayload(importInput, "İçe aktarma") },
                            enabled = !importing && importInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (importing) stringResource(R.string.preset_themes_applying)
                                else stringResource(R.string.custom_theme_import_button)
                            )
                        }
                    }
                }

                // --- User-created themes ---
                if (filteredPrivateThemes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.custom_themes_section),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    filteredPrivateThemes.forEach { theme ->
                        UserThemeCard(
                            theme = theme,
                            badge = badgeFor(theme.id),
                            stats = PresetThemeRepository.mergedStats(theme, stats[theme.id]),
                            isApplying = applyingId == theme.id,
                            isBusy = applyingId != null,
                            isSending = sendingId == theme.id,
                            isCommunity = false,
                            onStatsChanged = { reloadLocalData() },
                            onApply = { applyThemeWithFeedback(theme) },
                            onDelete = {
                                scope.launch {
                                    PresetThemeRepository.deleteCustomTheme(context, theme.id)
                                    reloadLocalData()
                                    val msg = context.getString(R.string.custom_theme_deleted)
                                    status = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCopyJson = {
                                val jsonText = PresetThemeRepository.themeToJson(theme, shareable = true)
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText(theme.name, jsonText))
                                val msg = context.getString(R.string.custom_theme_json_copied)
                                status = msg
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            onShareJson = {
                                val jsonText = PresetThemeRepository.themeToJson(theme, shareable = true)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, theme.name)
                                    putExtra(Intent.EXTRA_TEXT, jsonText)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(send, context.getString(R.string.custom_theme_share_title))
                                    )
                                }.onFailure {
                                    Toast.makeText(context, R.string.custom_theme_json_copied, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onShowQr = { showQrForTheme(theme) },
                            onSendCommunity = {
                                if (sendingId != null) return@UserThemeCard
                                scope.launch {
                                    sendingId = theme.id
                                    val jsonText = PresetThemeRepository.themeToJson(theme, shareable = true)
                                    val res = withContext(Dispatchers.IO) {
                                        TelegramComplaintSender.sendTheme(context, theme.name, jsonText)
                                    }
                                    sendingId = null
                                    if (res.ok) {
                                        PresetThemeRepository.markThemeCommunity(context, theme)
                                        reloadLocalData()
                                        status = "Tema topluluk galerisine eklendi ve gönderildi."
                                    } else {
                                        status = context.getString(
                                            R.string.custom_theme_community_error,
                                            res.error.orEmpty()
                                        )
                                    }
                                    Toast.makeText(context, status.orEmpty(), Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // --- Community gallery ---
                if (filteredCommunityThemes.isNotEmpty() || !filtersActive) {
                    Text(
                        "Topluluk Temaları",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    Text(
                        "Kullanıcıların paylaştığı temalar. Yıldız ver, yorum yaz ve en beğenilen temaları keşfet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    if (filteredCommunityThemes.isEmpty()) {
                        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                            Text(
                                "Henüz topluluk teması yok. \"Topluluğa Tema Yükle\" ile ilk temayı sen paylaşabilirsin.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        filteredCommunityThemes.forEach { theme ->
                            UserThemeCard(
                                theme = theme,
                                badge = badgeFor(theme.id),
                                stats = PresetThemeRepository.mergedStats(theme, stats[theme.id]),
                                isApplying = applyingId == theme.id,
                                isBusy = applyingId != null,
                                isSending = sendingId == theme.id,
                                isCommunity = true,
                                onStatsChanged = { reloadLocalData() },
                                onApply = { applyThemeWithFeedback(theme) },
                                onDelete = {
                                    scope.launch {
                                        PresetThemeRepository.deleteCustomTheme(context, theme.id)
                                        reloadLocalData()
                                        status = context.getString(R.string.custom_theme_deleted)
                                    }
                                },
                                onCopyJson = {
                                    val jsonText = PresetThemeRepository.themeToJson(theme, shareable = true)
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText(theme.name, jsonText))
                                    status = context.getString(R.string.custom_theme_json_copied)
                                },
                                onShareJson = {
                                    val jsonText = PresetThemeRepository.themeToJson(theme, shareable = true)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, theme.name)
                                        putExtra(Intent.EXTRA_TEXT, jsonText)
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(send, context.getString(R.string.custom_theme_share_title))
                                        )
                                    }
                                },
                                onShowQr = { showQrForTheme(theme) },
                                onSendCommunity = {}
                            )
                        }
                    }
                }

                // --- Remote preset themes ---
                Text(
                    stringResource(R.string.preset_themes_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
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
                } else if (filteredRemoteThemes.isEmpty()) {
                    Text(
                        "Aramanıza veya seçtiğiniz kategoriye uygun tema bulunamadı.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    filteredRemoteThemes.forEach { theme ->
                        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                ThemePreviewCardImage(theme)
                                Spacer(Modifier.height(10.dp))
                                ThemeBadge(badgeFor(theme.id))
                                Text(theme.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Kategori: ${PresetThemeRepository.categoryLabel(PresetThemeRepository.categoryOf(theme))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                if (theme.description.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(theme.description, style = MaterialTheme.typography.bodySmall)
                                }
                                ThemeStatsRow(PresetThemeRepository.mergedStats(theme, stats[theme.id]))
                                ThemeReviewsSection(
                                    theme = theme,
                                    stats = PresetThemeRepository.mergedStats(theme, stats[theme.id]),
                                    onStatsChanged = { reloadLocalData() }
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { applyThemeWithFeedback(theme) },
                                    enabled = applyingId == null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (applyingId == theme.id) stringResource(R.string.preset_themes_applying)
                                        else stringResource(R.string.preset_themes_apply)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = { showQrForTheme(theme) },
                                    enabled = !qrBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("QR Kod ile Paylaş")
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

private fun computeBadges(allThemes: List<PresetTheme>, stats: Map<String, ThemeStats>): ThemeBadges {
    val data = allThemes.distinctBy { it.id }.map {
        it.id to PresetThemeRepository.mergedStats(it, stats[it.id])
    }
    val weekly = data
        .filter { it.second.downloads > 0 }
        .maxWithOrNull(
            compareBy(
                { it.second.downloads },
                { it.second.averageRating },
                { it.second.ratingCount }
            )
        )?.first
        ?: data.filter { it.second.ratingCount > 0 }
            .maxWithOrNull(compareBy({ it.second.averageRating }, { it.second.ratingCount }))
            ?.first
    val trend = data
        .filter { it.second.ratingCount > 0 }
        .maxWithOrNull(
            compareBy(
                { it.second.averageRating },
                { it.second.ratingCount },
                { it.second.downloads }
            )
        )?.first
        ?.takeIf { it != weekly }
    return ThemeBadges(weekly, trend)
}

@Composable
private fun ThemeBadge(badge: String?) {
    if (badge.isNullOrBlank()) return
    Text(
        badge,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}

@Composable
private fun ThemeStatsRow(stats: ThemeStats) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "${stats.downloads} indirme",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "★ ${formatRating(stats.averageRating)} (${stats.ratingCount} oy)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatRating(value: Double): String =
    String.format(Locale.getDefault(), "%.1f", value)

@Composable
private fun ThemeReviewsSection(
    theme: PresetTheme,
    stats: ThemeStats,
    onStatsChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable(theme.id) { mutableStateOf(false) }
    var reviews by remember(theme.id) { mutableStateOf<List<ThemeReview>>(emptyList()) }
    var selectedStars by rememberSaveable(theme.id) { mutableStateOf(5) }
    var comment by rememberSaveable(theme.id) { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    LaunchedEffect(theme.id) {
        reviews = withContext(Dispatchers.IO) { PresetThemeRepository.getReviewsForTheme(context, theme.id) }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Yorumları Kapat" else "Yıldız Ver / Yorumlar (${reviews.size})")
        }
        Spacer(Modifier.weight(1f))
        if (stats.myRating > 0) {
            Text(
                "Oyunuz: ${"★".repeat(stats.myRating)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (expanded) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Puanınız:", style = MaterialTheme.typography.bodySmall)
            repeat(5) { index ->
                val star = index + 1
                Text(
                    "★",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (star <= selectedStars) Color(0xFFFFC107)
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .clickable { selectedStars = star }
                        .padding(horizontal = 3.dp)
                )
            }
        }
        OutlinedTextField(
            value = comment,
            onValueChange = { comment = it },
            label = { Text("Kısa yorumunuz (isteğe bağlı)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            enabled = !submitting
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = {
                if (submitting) return@Button
                scope.launch {
                    submitting = true
                    withContext(Dispatchers.IO) {
                        PresetThemeRepository.submitReview(context, theme.id, selectedStars, comment)
                    }
                    reviews = withContext(Dispatchers.IO) {
                        PresetThemeRepository.getReviewsForTheme(context, theme.id)
                    }
                    comment = ""
                    submitting = false
                    onStatsChanged()
                    Toast.makeText(context, "Puanınız ve yorumunuz kaydedildi.", Toast.LENGTH_SHORT).show()
                }
            },
            enabled = !submitting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (submitting) "Kaydediliyor…" else "Yıldız Ver ve Yorum Yap")
        }

        if (reviews.isEmpty()) {
            Text(
                "Henüz yorum yok. İlk yorumu siz yazın!",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            Spacer(Modifier.height(6.dp))
            reviews.take(25).forEach { review ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    )
                ) {
                    Column(Modifier.padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "★".repeat(review.stars) + "☆".repeat(5 - review.stars),
                                color = Color(0xFFFFC107),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                                    .format(Date(review.createdAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (review.comment.isNotBlank()) {
                            Text(
                                review.comment,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserThemeCard(
    theme: PresetTheme,
    badge: String?,
    stats: ThemeStats,
    isApplying: Boolean,
    isBusy: Boolean,
    isSending: Boolean,
    isCommunity: Boolean,
    onStatsChanged: () -> Unit,
    onApply: () -> Unit,
    onDelete: () -> Unit,
    onCopyJson: () -> Unit,
    onShareJson: () -> Unit,
    onShowQr: () -> Unit,
    onSendCommunity: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column(Modifier.padding(12.dp)) {
            ThemePreviewCardImage(theme)
            Spacer(Modifier.height(10.dp))
            ThemeBadge(badge)
            Text(theme.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "Kategori: ${PresetThemeRepository.categoryLabel(PresetThemeRepository.categoryOf(theme))}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp)
            )
            if (theme.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(theme.description, style = MaterialTheme.typography.bodySmall)
            }
            if (isCommunity) {
                Text(
                    "Toplulukta paylaşıldı",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            ThemeStatsRow(stats)
            ThemeReviewsSection(theme = theme, stats = stats, onStatsChanged = onStatsChanged)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onApply,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (isApplying) stringResource(R.string.preset_themes_applying)
                    else stringResource(R.string.custom_theme_apply)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(onClick = onCopyJson, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.custom_theme_copy_json), style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(onClick = onShareJson, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.custom_theme_share_json), style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(onClick = onShowQr, modifier = Modifier.weight(1f)) {
                    Text("QR Kod", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isCommunity) {
                    OutlinedButton(
                        onClick = onSendCommunity,
                        enabled = !isSending,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (isSending) stringResource(R.string.complaint_sending)
                            else stringResource(R.string.custom_theme_send_community),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.custom_theme_delete), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun CreateCustomThemeDialog(
    initialCommunityShare: Boolean,
    onDismiss: () -> Unit,
    onSaveAndApply: (name: String, colors: Map<String, String>, imageFile: File?, shareToCommunity: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var bgColor by remember { mutableStateOf("#101322") }
    var keysColor by remember { mutableStateOf("#252C5A") }
    var textColor by remember { mutableStateOf("#F5F7FC") }
    var accentColor by remember { mutableStateOf("#8A6BFF") }
    var selectedFile by remember { mutableStateOf<File?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var picking by remember { mutableStateOf(false) }
    var shareToCommunity by rememberSaveable { mutableStateOf(initialCommunityShare) }
    var error by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            picking = true
            error = null
            val res = runCatching {
                withContext(Dispatchers.IO) {
                    val file = PresetThemeRepository.copyImageToAppStorage(context, uri)
                    val bitmap = PresetThemeRepository.decodeBoundedBitmap(file.readBytes())
                        ?: throw IllegalStateException("Görsel çözümlenemedi.")
                    val palette = PresetThemeRepository.extractPaletteFromBitmap(bitmap)
                    Triple(file, bitmap, palette)
                }
            }
            picking = false
            res.onSuccess { (file, bitmap, palette) ->
                selectedFile = file
                previewBitmap = bitmap
                palette["background"]?.let { bgColor = it }
                palette["keys"]?.let { keysColor = it }
                palette["text"]?.let { textColor = it }
                palette["accent"]?.let { accentColor = it }
                Toast.makeText(context, R.string.custom_theme_image_selected, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                error = PresetThemeRepository.friendlyError(context, err)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!picking) onDismiss() },
        title = { Text(stringResource(R.string.custom_theme_create_button)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.custom_theme_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !picking
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { imagePicker.launch("image/*") },
                    enabled = !picking,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (picking) stringResource(R.string.preset_themes_loading)
                        else stringResource(R.string.custom_theme_pick_image)
                    )
                }
                val bmp = previewBitmap
                if (bmp != null) {
                    Spacer(Modifier.height(8.dp))
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.custom_theme_colors_label),
                    style = MaterialTheme.typography.labelLarge
                )
                HexField(stringResource(R.string.custom_theme_color_background), bgColor, { bgColor = it }, !picking)
                HexField(stringResource(R.string.custom_theme_color_keys), keysColor, { keysColor = it }, !picking)
                HexField(stringResource(R.string.custom_theme_color_text), textColor, { textColor = it }, !picking)
                HexField(stringResource(R.string.custom_theme_color_accent), accentColor, { accentColor = it }, !picking)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Topluluk galerisinde paylaş", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Tema, Topluluk Temaları bölümüne eklenir ve Telegram üzerinden geliştiriciye gönderilir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = shareToCommunity,
                        onCheckedChange = { shareToCommunity = it },
                        enabled = !picking
                    )
                }
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) {
                        error = context.getString(R.string.custom_theme_name_required)
                        return@Button
                    }
                    val fields = listOf(bgColor, keysColor, textColor, accentColor)
                    val invalid = fields.firstOrNull { !PresetThemeRepository.isValidHexColor(it) }
                    if (invalid != null) {
                        error = context.getString(R.string.custom_theme_invalid_colors, invalid)
                        return@Button
                    }
                    val palette = runCatching {
                        PresetThemeRepository.buildPalette(
                            PresetThemeRepository.normalizeHexColor(bgColor),
                            PresetThemeRepository.normalizeHexColor(keysColor),
                            PresetThemeRepository.normalizeHexColor(textColor),
                            PresetThemeRepository.normalizeHexColor(accentColor),
                        )
                    }.getOrElse { err ->
                        error = PresetThemeRepository.friendlyError(context, err)
                        return@Button
                    }
                    onSaveAndApply(trimmedName, palette, selectedFile, shareToCommunity)
                },
                enabled = !picking
            ) {
                Text(stringResource(R.string.custom_theme_save_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !picking) {
                Text(stringResource(R.string.custom_theme_cancel))
            }
        }
    )
}

@Composable
private fun HexField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
) {
    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = enabled
    )
}

@Composable
private fun ThemePreviewCardImage(theme: PresetTheme) {
    val context = LocalContext.current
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
                if (PresetThemeRepository.isSafeLocalImage(context, theme.previewUrl)) {
                    val path = if (theme.previewUrl.startsWith("file://")) {
                        android.net.Uri.parse(theme.previewUrl).path.orEmpty()
                    } else theme.previewUrl
                    val file = java.io.File(path)
                    if (file.length() > 8L * 1024 * 1024) null
                    else PresetThemeRepository.decodeBoundedBitmap(file.readBytes())
                } else {
                    val bytes = PresetThemeRepository.downloadPreviewBytes(theme.previewUrl)
                    PresetThemeRepository.decodeBoundedBitmap(bytes)
                }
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

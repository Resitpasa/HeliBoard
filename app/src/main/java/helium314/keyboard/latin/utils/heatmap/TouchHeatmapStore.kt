// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.heatmap

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.customization.LatinImeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object TouchHeatmapStore {
    private const val FILE_NAME = "heatmap.json"
    private const val BACKUP_SUFFIX = ".bak"
    private const val LAYOUT_OVERLAY_FILE = "heatmap_layout_adjusted.json"
    private const val LAYOUT_OVERLAY_PREV_FILE = "heatmap_layout_adjusted.prev.json"

    private val writeMutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isEnabled(context: Context): Boolean {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        return prefs.getBoolean(Settings.PREF_HEATMAP_ENABLED, Defaults.PREF_HEATMAP_ENABLED)
    }

    fun isPrivacyPaused(context: Context): Boolean {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        if (prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, Defaults.PREF_ALWAYS_INCOGNITO_MODE)) return true
        val values = Settings.getValues()
        if (values != null && values.mIncognitoModeEnabled) return true
        if (runCatching { LatinImeBridge.isCurrentFieldSensitive() }.getOrDefault(false)) return true
        return false
    }

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)
    fun layoutOverlayFile(context: Context): File = File(context.filesDir, LAYOUT_OVERLAY_FILE)
    private fun layoutOverlayPrevFile(context: Context): File = File(context.filesDir, LAYOUT_OVERLAY_PREV_FILE)

    suspend fun load(context: Context): TouchHeatmapData = withContext(Dispatchers.IO) {
        val f = file(context)
        if (!f.isFile) return@withContext TouchHeatmapData()
        runCatching {
            val text = f.readText(Charsets.UTF_8)
            TouchHeatmapLogic.json.decodeFromString(TouchHeatmapData.serializer(), text)
        }.getOrElse {
            Log.w("TouchHeatmapStore", "Failed to load heatmap: ${it.message}")
            TouchHeatmapData()
        }
    }

    suspend fun save(context: Context, data: TouchHeatmapData): Boolean = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            saveLocked(context, data)
        }
    }

    private fun saveLocked(context: Context, data: TouchHeatmapData): Boolean {
        return runCatching {
            val f = file(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            val pruned = TouchHeatmapLogic.enforceSize(TouchHeatmapLogic.prune(data, System.currentTimeMillis()))
            val bytes = TouchHeatmapLogic.json.encodeToString(TouchHeatmapData.serializer(), pruned)
                .toByteArray(Charsets.UTF_8)
            if (bytes.size > TouchHeatmapData.MAX_BYTES) return@runCatching false
            tmp.writeBytes(bytes)
            if (f.exists()) f.copyTo(File(context.filesDir, FILE_NAME + BACKUP_SUFFIX), overwrite = true)
            if (!tmp.renameTo(f)) {
                f.writeBytes(bytes)
                tmp.delete()
            }
            true
        }.getOrElse {
            Log.w("TouchHeatmapStore", "Failed to save heatmap: ${it.message}")
            false
        }
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            runCatching { file(context).delete() }
            runCatching { File(context.filesDir, FILE_NAME + BACKUP_SUFFIX).delete() }
            runCatching { File(context.filesDir, "$FILE_NAME.tmp").delete() }
        }
    }

    fun recordTouchAsync(
        context: Context,
        intendedKey: String,
        x: Float,
        y: Float,
        keyboardWidth: Int,
        keyboardHeight: Int,
        actualKey: String? = null,
        keyCenterNorm: Pair<Float, Float>? = null,
    ) {
        val appCtx = context.applicationContext
        ioScope.launch {
            runCatching {
                recordTouch(appCtx, intendedKey, x, y, keyboardWidth, keyboardHeight, actualKey, keyCenterNorm)
            }
        }
    }

    suspend fun recordTouch(
        context: Context,
        intendedKey: String,
        x: Float,
        y: Float,
        keyboardWidth: Int,
        keyboardHeight: Int,
        actualKey: String? = null,
        keyCenterNorm: Pair<Float, Float>? = null,
    ) {
        if (!isEnabled(context) || isPrivacyPaused(context)) return
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val f = file(context)
                val current = if (f.isFile) {
                    runCatching {
                        TouchHeatmapLogic.json.decodeFromString(TouchHeatmapData.serializer(), f.readText(Charsets.UTF_8))
                    }.getOrElse { TouchHeatmapData() }
                } else {
                    TouchHeatmapData()
                }
                val updated = TouchHeatmapLogic.record(
                    data = current,
                    intendedKey = intendedKey,
                    x = x,
                    y = y,
                    width = keyboardWidth,
                    height = keyboardHeight,
                    nowMs = System.currentTimeMillis(),
                    actualKey = actualKey,
                    keyCenterNorm = keyCenterNorm,
                )
                saveLocked(context, updated)
            }
        }
    }

    suspend fun applySuggestion(
        context: Context,
        shifts: Map<String, Pair<Float, Float>>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (shifts.isEmpty()) return@withContext false
        writeMutex.withLock {
            runCatching {
                val target = layoutOverlayFile(context)
                val prev = layoutOverlayPrevFile(context)
                val existingJson = if (target.isFile) target.readText(Charsets.UTF_8) else null
                if (existingJson != null) {
                    prev.writeText(existingJson, Charsets.UTF_8)
                } else {
                    prev.writeText("", Charsets.UTF_8)
                }
                val nextJson = TouchHeatmapLogic.applyShiftsToLayoutJson(existingJson, shifts, System.currentTimeMillis())
                val tmp = File(context.filesDir, "$LAYOUT_OVERLAY_FILE.tmp")
                tmp.writeText(nextJson, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(nextJson, Charsets.UTF_8)
                    tmp.delete()
                }
                true
            }.getOrElse {
                Log.w("TouchHeatmapStore", "Failed to apply layout suggestion: ${it.message}")
                false
            }
        }
    }

    suspend fun undoLastSuggestion(context: Context): Boolean = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            runCatching {
                val target = layoutOverlayFile(context)
                val prev = layoutOverlayPrevFile(context)
                if (!prev.isFile) return@runCatching false
                val content = prev.readText(Charsets.UTF_8)
                if (content.isBlank()) {
                    target.delete()
                } else {
                    target.writeText(content, Charsets.UTF_8)
                }
                prev.delete()
                true
            }.getOrElse {
                Log.w("TouchHeatmapStore", "Failed to undo layout suggestion: ${it.message}")
                false
            }
        }
    }

    fun hasUndoState(context: Context): Boolean = layoutOverlayPrevFile(context).isFile

    fun currentLayoutVersion(context: Context): Int {
        val f = layoutOverlayFile(context)
        if (!f.isFile) return 0
        return runCatching {
            val text = f.readText(Charsets.UTF_8)
            val parsed = TouchHeatmapLogic.json.decodeFromString(HeatmapLayoutOverlay.serializer(), text)
            parsed.layoutVersion
        }.getOrDefault(1)
    }
}

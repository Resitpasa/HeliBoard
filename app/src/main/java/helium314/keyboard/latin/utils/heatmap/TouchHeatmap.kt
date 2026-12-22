// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.heatmap

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@Serializable
data class HeatmapPoint(
    val x: Float,
    val y: Float,
    val t: Long,
)

@Serializable
data class KeyHeatmapEntry(
    val key: String,
    val samples: MutableList<HeatmapPoint> = mutableListOf(),
    val histogram: MutableMap<String, Int> = mutableMapOf(),
    var total: Int = 0,
    var wrongNeighbors: MutableMap<String, Int> = mutableMapOf(),
    var centerX: Float? = null,
    var centerY: Float? = null,
)

@Serializable
data class TouchHeatmapData(
    val schemaVersion: Int = CURRENT_SCHEMA,
    val updatedAt: Long = 0L,
    val keys: MutableMap<String, KeyHeatmapEntry> = mutableMapOf(),
) {
    companion object {
        const val CURRENT_SCHEMA = 1
        const val MAX_BYTES = 2 * 1024 * 1024
        const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
        const val MAX_SAMPLES_PER_KEY = 200
        const val HISTOGRAM_BINS = 10
    }
}

@Serializable
data class KeyShiftSuggestion(
    val key: String,
    val baseCenterX: Float,
    val baseCenterY: Float,
    val dx: Float,
    val dy: Float,
    val sampleCount: Int,
) {
    val suggestedCenterX: Float get() = (baseCenterX + dx).coerceIn(0f, 1f)
    val suggestedCenterY: Float get() = (baseCenterY + dy).coerceIn(0f, 1f)
}

@Serializable
data class HeatmapLayoutOverlay(
    val schemaVersion: Int = TouchHeatmapData.CURRENT_SCHEMA,
    val layoutVersion: Int = 1,
    val createdAt: Long = 0L,
    val shifts: Map<String, Pair<Float, Float>> = emptyMap(),
)

object TouchHeatmapLogic {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prettyJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun normalize(x: Float, y: Float, width: Int, height: Int): Pair<Float, Float>? {
        if (width <= 0 || height <= 0) return null
        val nx = (x / width.toFloat()).coerceIn(0f, 1f)
        val ny = (y / height.toFloat()).coerceIn(0f, 1f)
        return nx to ny
    }

    fun histogramBin(nx: Float, ny: Float, bins: Int = TouchHeatmapData.HISTOGRAM_BINS): String {
        val bx = floor(nx.coerceIn(0f, 1f) * bins).toInt().coerceIn(0, bins - 1)
        val by = floor(ny.coerceIn(0f, 1f) * bins).toInt().coerceIn(0, bins - 1)
        return "$bx:$by"
    }

    fun rebuildHistogram(samples: List<HeatmapPoint>, bins: Int = TouchHeatmapData.HISTOGRAM_BINS): MutableMap<String, Int> {
        val map = mutableMapOf<String, Int>()
        samples.forEach { p ->
            val bin = histogramBin(p.x, p.y, bins)
            map[bin] = (map[bin] ?: 0) + 1
        }
        return map
    }

    fun prune(data: TouchHeatmapData, nowMs: Long): TouchHeatmapData {
        val minTime = nowMs - TouchHeatmapData.MAX_AGE_MS
        val prunedKeys = mutableMapOf<String, KeyHeatmapEntry>()
        data.keys.forEach { (k, entry) ->
            val kept = entry.samples.filter { it.t >= minTime }.takeLast(TouchHeatmapData.MAX_SAMPLES_PER_KEY).toMutableList()
            val wrong = if (kept.isEmpty()) mutableMapOf() else entry.wrongNeighbors.filterValues { it > 0 }.toMutableMap()
            if (kept.isNotEmpty() || wrong.isNotEmpty()) {
                prunedKeys[k] = entry.copy(
                    samples = kept,
                    histogram = rebuildHistogram(kept),
                    total = kept.size,
                    wrongNeighbors = wrong,
                )
            }
        }
        return data.copy(schemaVersion = TouchHeatmapData.CURRENT_SCHEMA, updatedAt = nowMs, keys = prunedKeys)
    }

    fun record(
        data: TouchHeatmapData,
        intendedKey: String,
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        nowMs: Long,
        actualKey: String? = null,
        keyCenterNorm: Pair<Float, Float>? = null,
        maxBytes: Int = TouchHeatmapData.MAX_BYTES,
    ): TouchHeatmapData {
        val norm = normalize(x, y, width, height) ?: return data
        val working = prune(data, nowMs)
        val entry = working.keys.getOrPut(intendedKey) { KeyHeatmapEntry(key = intendedKey) }.let {
            it.copy(
                samples = it.samples.toMutableList(),
                histogram = it.histogram.toMutableMap(),
                wrongNeighbors = it.wrongNeighbors.toMutableMap(),
            )
        }
        entry.samples.add(HeatmapPoint(norm.first, norm.second, nowMs))
        if (entry.samples.size > TouchHeatmapData.MAX_SAMPLES_PER_KEY) {
            val drop = entry.samples.size - TouchHeatmapData.MAX_SAMPLES_PER_KEY
            repeat(drop) { entry.samples.removeAt(0) }
            entry.histogram.clear()
            entry.histogram.putAll(rebuildHistogram(entry.samples))
        } else {
            val bin = histogramBin(norm.first, norm.second)
            entry.histogram[bin] = (entry.histogram[bin] ?: 0) + 1
        }
        entry.total = entry.samples.size
        if (keyCenterNorm != null) {
            entry.centerX = keyCenterNorm.first.coerceIn(0f, 1f)
            entry.centerY = keyCenterNorm.second.coerceIn(0f, 1f)
        }
        if (!actualKey.isNullOrEmpty() && actualKey != intendedKey) {
            entry.wrongNeighbors[actualKey] = (entry.wrongNeighbors[actualKey] ?: 0) + 1
        }
        working.keys[intendedKey] = entry
        return enforceSize(working.copy(updatedAt = nowMs), maxBytes)
    }

    fun enforceSize(data: TouchHeatmapData, maxBytes: Int = TouchHeatmapData.MAX_BYTES): TouchHeatmapData {
        val workingKeys = data.keys.mapValues { (_, e) ->
            e.copy(
                samples = e.samples.toMutableList(),
                histogram = e.histogram.toMutableMap(),
                wrongNeighbors = e.wrongNeighbors.toMutableMap(),
            )
        }.toMutableMap()
        var current = data.copy(keys = workingKeys)
        var raw = json.encodeToString(TouchHeatmapData.serializer(), current)
        while (raw.toByteArray(Charsets.UTF_8).size > maxBytes && current.keys.isNotEmpty()) {
            var oldestKey: String? = null
            var oldestTime = Long.MAX_VALUE
            current.keys.forEach { (k, e) ->
                val t = e.samples.firstOrNull()?.t ?: Long.MAX_VALUE
                if (t < oldestTime) {
                    oldestTime = t
                    oldestKey = k
                }
            }
            val k = oldestKey ?: break
            val e = current.keys[k] ?: break
            if (e.samples.isNotEmpty()) {
                val removed = e.samples.removeAt(0)
                val bin = histogramBin(removed.x, removed.y)
                val nextCount = (e.histogram[bin] ?: 0) - 1
                if (nextCount > 0) e.histogram[bin] = nextCount else e.histogram.remove(bin)
            }
            e.total = e.samples.size
            if (e.samples.isEmpty()) {
                current.keys.remove(k)
            }
            raw = json.encodeToString(TouchHeatmapData.serializer(), current)
        }
        return current
    }

    fun centroid(entry: KeyHeatmapEntry): Pair<Float, Float>? {
        if (entry.samples.isEmpty()) return null
        var sx = 0f
        var sy = 0f
        entry.samples.forEach {
            sx += it.x
            sy += it.y
        }
        return (sx / entry.samples.size) to (sy / entry.samples.size)
    }

    fun extractStoredCenters(data: TouchHeatmapData): Map<String, Pair<Float, Float>> {
        val out = mutableMapOf<String, Pair<Float, Float>>()
        data.keys.forEach { (key, entry) ->
            val cx = entry.centerX
            val cy = entry.centerY
            if (cx != null && cy != null) out[key] = cx to cy
        }
        return out
    }

    /**
     * Suggest center shifts (normalized dx, dy) per key, limited to +/- [maxShift] (default 10%).
     * Positive dx moves center right, positive dy moves center down.
     */
    fun suggestCenterShifts(
        data: TouchHeatmapData,
        keyCenters: Map<String, Pair<Float, Float>>,
        maxShift: Float = 0.10f,
        minSamples: Int = 20,
    ): Map<String, Pair<Float, Float>> {
        val out = mutableMapOf<String, Pair<Float, Float>>()
        keyCenters.forEach { (key, center) ->
            val entry = data.keys[key] ?: return@forEach
            if (entry.samples.size < minSamples) return@forEach
            val c = centroid(entry) ?: return@forEach
            val dx = (c.first - center.first).coerceIn(-maxShift, maxShift)
            val dy = (c.second - center.second).coerceIn(-maxShift, maxShift)
            if (abs(dx) >= 0.01f || abs(dy) >= 0.01f) {
                out[key] = dx to dy
            }
        }
        return out
    }

    fun buildSuggestions(
        data: TouchHeatmapData,
        keyCenters: Map<String, Pair<Float, Float>> = extractStoredCenters(data),
        maxShift: Float = 0.10f,
        minSamples: Int = 20,
    ): List<KeyShiftSuggestion> {
        val shifts = suggestCenterShifts(data, keyCenters, maxShift, minSamples)
        return shifts.mapNotNull { (key, shift) ->
            val base = keyCenters[key] ?: return@mapNotNull null
            val entry = data.keys[key] ?: return@mapNotNull null
            KeyShiftSuggestion(
                key = key,
                baseCenterX = base.first,
                baseCenterY = base.second,
                dx = shift.first,
                dy = shift.second,
                sampleCount = entry.samples.size,
            )
        }.sortedByDescending { abs(it.dx) + abs(it.dy) }
    }

    fun topWrongNeighbors(data: TouchHeatmapData, limit: Int = 8): List<Triple<String, String, Int>> {
        val list = mutableListOf<Triple<String, String, Int>>()
        data.keys.forEach { (intended, entry) ->
            entry.wrongNeighbors.forEach { (actual, count) ->
                if (count > 0) list.add(Triple(intended, actual, count))
            }
        }
        return list.sortedByDescending { it.third }.take(limit)
    }

    /**
     * Writes shifts as a new versioned layout JSON while preserving unknown properties.
     * Bumps "heatmapVersion" (or creates a new overlay object if [layoutJson] is empty/null).
     */
    fun applyShiftsToLayoutJson(
        layoutJson: String?,
        shifts: Map<String, Pair<Float, Float>>,
        nowMs: Long = 0L,
    ): String {
        val baseText = layoutJson?.takeIf { it.isNotBlank() }
        if (baseText == null) {
            return prettyJson.encodeToString(
                HeatmapLayoutOverlay.serializer(),
                HeatmapLayoutOverlay(
                    schemaVersion = TouchHeatmapData.CURRENT_SCHEMA,
                    layoutVersion = 1,
                    createdAt = nowMs,
                    shifts = shifts,
                ),
            )
        }
        return runCatching {
            val root = Json.parseToJsonElement(baseText)
            val mutated = applyShiftsToElement(root, shifts)
            val withVersion = if (mutated is JsonObject) {
                val nextVersion = (mutated["heatmapVersion"] as? JsonPrimitive)?.intOrNull?.plus(1)
                    ?: (mutated["layoutVersion"] as? JsonPrimitive)?.intOrNull?.plus(1)
                    ?: 1
                val shiftObj = JsonObject(
                    shifts.mapValues { (_, pair) ->
                        JsonObject(
                            mapOf(
                                "dx" to JsonPrimitive((pair.first * 1000f).roundToInt() / 1000f),
                                "dy" to JsonPrimitive((pair.second * 1000f).roundToInt() / 1000f),
                            )
                        )
                    }
                )
                JsonObject(
                    mutated.toMutableMap().apply {
                        put("schemaVersion", JsonPrimitive(TouchHeatmapData.CURRENT_SCHEMA))
                        put("layoutVersion", JsonPrimitive(nextVersion))
                        put("heatmapVersion", JsonPrimitive(nextVersion))
                        put("heatmapUpdatedAt", JsonPrimitive(nowMs))
                        put("heatmapShifts", shiftObj)
                    }
                )
            } else {
                mutated
            }
            prettyJson.encodeToString(JsonElement.serializer(), withVersion)
        }.getOrElse { baseText }
    }

    private fun applyShiftsToElement(
        element: JsonElement,
        shifts: Map<String, Pair<Float, Float>>,
    ): JsonElement {
        return when (element) {
            is JsonObject -> {
                val keyName = element["label"]?.toString()?.trim('"')
                    ?: element["primary"]?.toString()?.trim('"')
                    ?: element["code"]?.toString()?.trim('"')
                val shift = keyName?.let { shifts[it] }
                val newMap = element.toMutableMap()
                if (shift != null) {
                    fun shiftField(name: String, delta: Float) {
                        val v = newMap[name] as? JsonPrimitive ?: return
                        val num = v.content.toFloatOrNull() ?: return
                        val shifted = (num + delta).coerceIn(0f, 1f)
                        newMap[name] = JsonPrimitive((shifted * 1000f).roundToInt() / 1000f)
                    }
                    if (newMap.containsKey("centerX")) shiftField("centerX", shift.first)
                    if (newMap.containsKey("centerY")) shiftField("centerY", shift.second)
                    if (newMap.containsKey("xNorm")) shiftField("xNorm", shift.first)
                    if (newMap.containsKey("yNorm")) shiftField("yNorm", shift.second)
                }
                newMap.entries.forEach { (k, v) ->
                    if (k != "heatmapShifts") {
                        newMap[k] = applyShiftsToElement(v, shifts)
                    }
                }
                JsonObject(newMap)
            }
            is JsonArray -> JsonArray(element.map { applyShiftsToElement(it, shifts) })
            else -> element
        }
    }
}

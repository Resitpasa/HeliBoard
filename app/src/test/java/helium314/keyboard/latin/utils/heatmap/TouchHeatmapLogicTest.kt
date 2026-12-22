// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.heatmap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TouchHeatmapLogicTest {
    @Test
    fun normalize_clampsToUnitRange() {
        val n = TouchHeatmapLogic.normalize(50f, 25f, 100, 50)
        assertNotNull(n)
        assertEquals(0.5f, n.first, 0.0001f)
        assertEquals(0.5f, n.second, 0.0001f)
        val clamped = TouchHeatmapLogic.normalize(-10f, 150f, 100, 100)
        assertNotNull(clamped)
        assertEquals(0f, clamped.first, 0.0001f)
        assertEquals(1f, clamped.second, 0.0001f)
        assertNull(TouchHeatmapLogic.normalize(1f, 1f, 0, 10))
    }

    @Test
    fun record_updatesHistogramAndNeighbors() {
        val now = 1_000_000L
        var d = TouchHeatmapData()
        d = TouchHeatmapLogic.record(d, "a", 15f, 15f, 100, 100, now, actualKey = "s", keyCenterNorm = 0.2f to 0.2f)
        d = TouchHeatmapLogic.record(d, "a", 18f, 12f, 100, 100, now + 10, actualKey = "a", keyCenterNorm = 0.2f to 0.2f)
        val e = d.keys["a"]
        assertNotNull(e)
        assertEquals(2, e.total)
        assertEquals(2, e.histogram["1:1"])
        assertEquals(1, e.wrongNeighbors["s"])
        assertTrue("a" !in e.wrongNeighbors)
        assertEquals(0.2f, e.centerX!!, 0.0001f)
    }

    @Test
    fun suggestCenterShifts_limitedAndNeedsSamples() {
        var d = TouchHeatmapData()
        val now = 10_000L
        repeat(30) {
            d = TouchHeatmapLogic.record(d, "a", 80f, 50f, 100, 100, now + it, keyCenterNorm = 0.5f to 0.5f)
        }
        val shifts = TouchHeatmapLogic.suggestCenterShifts(d, mapOf("a" to (0.5f to 0.5f)), maxShift = 0.10f, minSamples = 20)
        val s = shifts["a"]
        assertNotNull(s)
        assertEquals(0.10f, s.first, 0.001f) // capped at 10%
        assertEquals(0.0f, s.second, 0.001f)

        val built = TouchHeatmapLogic.buildSuggestions(d, minSamples = 20)
        assertEquals(1, built.size)
        assertEquals(0.60f, built.single().suggestedCenterX, 0.001f)

        val noShift = TouchHeatmapLogic.suggestCenterShifts(d, mapOf("a" to (0.5f to 0.5f)), minSamples = 100)
        assertTrue(noShift.isEmpty())
    }

    @Test
    fun prune_removesOldSamplesAndRebuildsHistogram() {
        val now = 100L * 24 * 60 * 60 * 1000
        var d = TouchHeatmapData()
        d = TouchHeatmapLogic.record(d, "a", 15f, 15f, 100, 100, now - TouchHeatmapData.MAX_AGE_MS - 1000, actualKey = "s")
        d = TouchHeatmapLogic.record(d, "a", 85f, 85f, 100, 100, now)
        val pruned = TouchHeatmapLogic.prune(d, now)
        val e = pruned.keys["a"]
        assertNotNull(e)
        assertEquals(1, e.total)
        assertEquals(0.85f, e.samples.single().x, 0.001f)
        assertEquals(1, e.histogram["8:8"])
        assertNull(e.histogram["1:1"])
    }

    @Test
    fun applyShiftsToLayoutJson_bumpsVersionAndShiftsNormalizedCoords() {
        val base = """{"keys":[{"label":"a","centerX":0.5,"centerY":0.5}]}"""
        val v1 = TouchHeatmapLogic.applyShiftsToLayoutJson(base, mapOf("a" to (0.05f to -0.02f)), nowMs = 100L)
        val obj1 = Json.parseToJsonElement(v1).jsonObject
        assertEquals(1, obj1["layoutVersion"]!!.jsonPrimitive.int)
        val v2 = TouchHeatmapLogic.applyShiftsToLayoutJson(v1, mapOf("a" to (0.01f to 0.0f)), nowMs = 200L)
        val obj2 = Json.parseToJsonElement(v2).jsonObject
        assertEquals(2, obj2["layoutVersion"]!!.jsonPrimitive.int)
    }

    @Test
    fun enforceSize_dropsOldestSamplesToRespectLimit() {
        var d = TouchHeatmapData()
        repeat(20) { i ->
            d = TouchHeatmapLogic.record(d, "a", 50f, 50f, 100, 100, 1000L + i)
        }
        val capped = TouchHeatmapLogic.enforceSize(d, maxBytes = 400)
        val encoded = TouchHeatmapLogic.json.encodeToString(TouchHeatmapData.serializer(), capped)
        assertTrue(encoded.toByteArray(Charsets.UTF_8).size <= 400)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.accessibility

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DwellStateMachineTest {
    private val enabledConfig = DwellConfig(
        enabled = true,
        durationMs = 600L,
        tolerancePx = 24f,
    )

    @Test fun `starts in idle state`() {
        val sm = DwellStateMachine()
        assertEquals(DwellState.IDLE, sm.state)
        assertEquals(0f, sm.progress)
    }

    @Test fun `disabled config keeps state idle`() {
        val sm = DwellStateMachine()
        val state = sm.onDown(
            pointerId = 0,
            keyCode = 'a'.code,
            x = 100f,
            y = 100f,
            nowMs = 1000L,
            config = DwellConfig(enabled = false),
        )
        assertEquals(DwellState.IDLE, state)
        assertEquals(DwellState.IDLE, sm.state)
    }

    @Test fun `blocked by system accessibility keeps state idle`() {
        val sm = DwellStateMachine()
        val state = sm.onDown(
            pointerId = 0,
            keyCode = 'a'.code,
            x = 100f,
            y = 100f,
            nowMs = 1000L,
            config = enabledConfig,
            blockedBySystemAccessibility = true,
        )
        assertEquals(DwellState.IDLE, state)
        assertEquals(DwellState.IDLE, sm.state)
    }

    @Test fun `idle to pressing to fired via ticks`() {
        val sm = DwellStateMachine()
        assertEquals(DwellState.PRESSING, sm.onDown(1, 'k'.code, 50f, 80f, 1000L, enabledConfig))
        assertEquals(DwellState.PRESSING, sm.onTick(1300L, enabledConfig))
        assertEquals(0.5f, sm.progress, 0.001f)
        assertEquals(DwellState.FIRED, sm.onTick(1600L, enabledConfig))
        assertEquals(1f, sm.progress, 0.001f)
        // Further ticks do not revert or alter fired state.
        assertEquals(DwellState.FIRED, sm.onTick(2000L, enabledConfig))
    }

    @Test fun `movement within tolerance stays pressing and can fire`() {
        val sm = DwellStateMachine()
        sm.onDown(0, 'b'.code, 100f, 100f, 1000L, enabledConfig)
        // Exact boundary distance = 24f (within tolerance).
        assertEquals(DwellState.PRESSING, sm.onMove(0, 124f, 100f, 1200L, enabledConfig))
        assertTrue(sm.progress > 0f && sm.progress < 1f)
        // Diagonal inside circle: hypot(15, 15) ≈ 21.21 <= 24.
        assertEquals(DwellState.FIRED, sm.onMove(0, 115f, 115f, 1600L, enabledConfig))
    }

    @Test fun `movement beyond tolerance cancels dwell`() {
        val sm = DwellStateMachine()
        sm.onDown(0, 'c'.code, 100f, 100f, 1000L, enabledConfig)
        // Diagonal outside circle: hypot(18, 18) ≈ 25.46 > 24.
        assertEquals(DwellState.CANCELLED, sm.onMove(0, 118f, 118f, 1400L, enabledConfig))
        assertEquals(0f, sm.progress)
        // Subsequent ticks remain cancelled.
        assertEquals(DwellState.CANCELLED, sm.onTick(2000L, enabledConfig))
    }

    @Test fun `releasing before duration cancels dwell`() {
        val sm = DwellStateMachine()
        sm.onDown(0, 'd'.code, 10f, 10f, 500L, enabledConfig)
        assertEquals(DwellState.PRESSING, sm.onTick(800L, enabledConfig))
        assertEquals(DwellState.CANCELLED, sm.onUp(0))
        sm.reset()
        assertEquals(DwellState.IDLE, sm.state)
    }

    @Test fun `releasing after fired keeps fired until reset`() {
        val sm = DwellStateMachine()
        sm.onDown(0, 'e'.code, 10f, 10f, 500L, enabledConfig)
        assertEquals(DwellState.FIRED, sm.onTick(1100L, enabledConfig))
        assertEquals(DwellState.FIRED, sm.onUp(0))
        sm.reset()
        assertEquals(DwellState.IDLE, sm.state)
    }

    @Test fun `cancel event cancels active press`() {
        val sm = DwellStateMachine()
        sm.onDown(0, 'f'.code, 10f, 10f, 500L, enabledConfig)
        assertEquals(DwellState.CANCELLED, sm.onCancel())
        assertEquals(DwellState.CANCELLED, sm.onCancel())
    }

    @Test fun `ignores move and up from other pointers`() {
        val sm = DwellStateMachine()
        sm.onDown(2, 'g'.code, 10f, 10f, 500L, enabledConfig)
        assertEquals(DwellState.PRESSING, sm.onMove(99, 500f, 500f, 700L, enabledConfig))
        assertEquals(DwellState.PRESSING, sm.onUp(99))
        assertEquals(DwellState.FIRED, sm.onTick(1100L, enabledConfig))
    }

    @Test fun `config clamps duration and tolerance to allowed bounds`() {
        val low = DwellConfig(enabled = true, durationMs = 50L, tolerancePx = 0f).clamped()
        assertEquals(DwellConfig.MIN_DURATION_MS, low.durationMs)
        assertEquals(DwellConfig.MIN_TOLERANCE_PX, low.tolerancePx)

        val high = DwellConfig(enabled = true, durationMs = 5000L, tolerancePx = 500f).clamped()
        assertEquals(DwellConfig.MAX_DURATION_MS, high.durationMs)
        assertEquals(DwellConfig.MAX_TOLERANCE_PX, high.tolerancePx)
    }
}

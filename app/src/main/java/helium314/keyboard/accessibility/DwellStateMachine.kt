// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.accessibility

import kotlin.math.hypot

/** Lifecycle states for dwell-to-type touch activation. */
enum class DwellState {
    IDLE,
    PRESSING,
    FIRED,
    CANCELLED,
}

/** Configuration for dwell-to-type behavior. */
data class DwellConfig(
    val enabled: Boolean = DEFAULT_ENABLED,
    val durationMs: Long = DEFAULT_DURATION_MS,
    val tolerancePx: Float = DEFAULT_TOLERANCE_PX,
) {
    fun clamped(): DwellConfig = copy(
        durationMs = durationMs.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS),
        tolerancePx = tolerancePx.coerceIn(MIN_TOLERANCE_PX, MAX_TOLERANCE_PX),
    )

    companion object {
        const val DEFAULT_ENABLED = false
        const val DEFAULT_DURATION_MS = 600L
        const val MIN_DURATION_MS = 300L
        const val MAX_DURATION_MS = 1500L
        const val DEFAULT_TOLERANCE_PX = 24f
        const val MIN_TOLERANCE_PX = 8f
        const val MAX_TOLERANCE_PX = 120f
    }
}

/** Immutable snapshot of the dwell state machine for UI rendering and testing. */
data class DwellSnapshot(
    val state: DwellState = DwellState.IDLE,
    val pointerId: Int = NO_POINTER,
    val keyCode: Int = NO_KEY_CODE,
    val startX: Float = 0f,
    val startY: Float = 0f,
    val currentX: Float = 0f,
    val currentY: Float = 0f,
    val startTimeMs: Long = 0L,
    val progress: Float = 0f,
) {
    companion object {
        const val NO_POINTER = -1
        const val NO_KEY_CODE = 0
    }
}

/**
 * Pure state machine managing dwell-to-type transitions:
 * idle -> pressing -> fired | cancelled.
 */
class DwellStateMachine {
    var snapshot: DwellSnapshot = DwellSnapshot()
        private set

    val state: DwellState
        get() = snapshot.state

    val progress: Float
        get() = snapshot.progress

    fun onDown(
        pointerId: Int,
        keyCode: Int,
        x: Float,
        y: Float,
        nowMs: Long,
        config: DwellConfig,
        blockedBySystemAccessibility: Boolean = false,
    ): DwellState {
        val effective = config.clamped()
        if (!effective.enabled || blockedBySystemAccessibility) {
            reset()
            return DwellState.IDLE
        }
        snapshot = DwellSnapshot(
            state = DwellState.PRESSING,
            pointerId = pointerId,
            keyCode = keyCode,
            startX = x,
            startY = y,
            currentX = x,
            currentY = y,
            startTimeMs = nowMs,
            progress = 0f,
        )
        return DwellState.PRESSING
    }

    fun onMove(
        pointerId: Int,
        x: Float,
        y: Float,
        nowMs: Long,
        config: DwellConfig,
    ): DwellState {
        val current = snapshot
        if (current.state != DwellState.PRESSING || pointerId != current.pointerId) {
            return current.state
        }
        val effective = config.clamped()
        val distance = hypot(x - current.startX, y - current.startY)
        if (distance > effective.tolerancePx) {
            snapshot = current.copy(
                state = DwellState.CANCELLED,
                currentX = x,
                currentY = y,
                progress = 0f,
            )
            return DwellState.CANCELLED
        }
        val nextProgress = computeProgress(current.startTimeMs, nowMs, effective.durationMs)
        val nextState = if (nextProgress >= 1f) DwellState.FIRED else DwellState.PRESSING
        snapshot = current.copy(
            state = nextState,
            currentX = x,
            currentY = y,
            progress = nextProgress,
        )
        return nextState
    }

    fun onTick(nowMs: Long, config: DwellConfig): DwellState {
        val current = snapshot
        if (current.state != DwellState.PRESSING) {
            return current.state
        }
        val effective = config.clamped()
        val nextProgress = computeProgress(current.startTimeMs, nowMs, effective.durationMs)
        val nextState = if (nextProgress >= 1f) DwellState.FIRED else DwellState.PRESSING
        snapshot = current.copy(
            state = nextState,
            progress = nextProgress,
        )
        return nextState
    }

    fun onUp(pointerId: Int): DwellState {
        val current = snapshot
        if (pointerId != current.pointerId) {
            return current.state
        }
        if (current.state == DwellState.PRESSING) {
            snapshot = current.copy(
                state = DwellState.CANCELLED,
                progress = 0f,
            )
            return DwellState.CANCELLED
        }
        return current.state
    }

    fun onCancel(): DwellState {
        val current = snapshot
        if (current.state == DwellState.PRESSING) {
            snapshot = current.copy(
                state = DwellState.CANCELLED,
                progress = 0f,
            )
            return DwellState.CANCELLED
        }
        return current.state
    }

    fun reset() {
        snapshot = DwellSnapshot()
    }

    private fun computeProgress(startTimeMs: Long, nowMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 1f
        val elapsed = (nowMs - startTimeMs).coerceAtLeast(0L)
        return (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.accessibility

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyDetector
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import kotlin.math.min

/**
 * Coordinates dwell-to-type touch tracking, key activation, and the circular progress ring overlay.
 * Automatically stays inactive when disabled or when TalkBack / Switch Access is active.
 */
class DwellController(
    private val view: View,
    private val onFireKey: (Key) -> Unit,
) {
    private val stateMachine = DwellStateMachine()
    private val ringBounds = RectF()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var activeKey: Key? = null
    private var activeConfig: DwellConfig = DwellConfig()
    private var tickerRunning = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            tickerRunning = false
            val key = activeKey ?: return
            val nextState = stateMachine.onTick(SystemClock.uptimeMillis(), activeConfig)
            invalidateKey(key)
            when (nextState) {
                DwellState.PRESSING -> scheduleTick()
                DwellState.FIRED -> {
                    activeKey = null
                    onFireKey(key)
                }
                DwellState.CANCELLED, DwellState.IDLE -> activeKey = null
            }
        }
    }

    fun onTouchEvent(event: MotionEvent, keyDetector: KeyDetector): Boolean {
        val config = readConfig()
        val blocked = AccessibilityUtils.instance.shouldSuspendDwellForSystemAccessibility()
        if (!config.enabled || blocked) {
            if (activeKey != null || stateMachine.state != DwellState.IDLE) {
                cancel()
            }
            return false
        }

        val action = event.actionMasked
        val index = event.actionIndex
        val pointerId = event.getPointerId(index)

        return when (action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.getX(index)
                val y = event.getY(index)
                val hitKey = keyDetector.detectHitKey(x.toInt(), y.toInt()) ?: return false
                activeConfig = config
                val state = stateMachine.onDown(
                    pointerId = pointerId,
                    keyCode = hitKey.code,
                    x = x,
                    y = y,
                    nowMs = SystemClock.uptimeMillis(),
                    config = config,
                    blockedBySystemAccessibility = false,
                )
                if (state == DwellState.PRESSING) {
                    activeKey = hitKey
                    invalidateKey(hitKey)
                    scheduleTick()
                    true
                } else {
                    false
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val key = activeKey ?: return false
                val trackedIdx = event.findPointerIndex(stateMachine.snapshot.pointerId)
                if (trackedIdx < 0) return true
                val nextState = stateMachine.onMove(
                    pointerId = stateMachine.snapshot.pointerId,
                    x = event.getX(trackedIdx),
                    y = event.getY(trackedIdx),
                    nowMs = SystemClock.uptimeMillis(),
                    config = activeConfig,
                )
                when (nextState) {
                    DwellState.FIRED -> {
                        stopTick()
                        activeKey = null
                        invalidateKey(key)
                        onFireKey(key)
                    }
                    DwellState.CANCELLED -> {
                        stopTick()
                        activeKey = null
                        invalidateKey(key)
                    }
                    DwellState.PRESSING -> invalidateKey(key)
                    DwellState.IDLE -> stopTick()
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val key = activeKey
                if (pointerId == stateMachine.snapshot.pointerId || action == MotionEvent.ACTION_UP) {
                    stopTick()
                    stateMachine.onUp(pointerId)
                    stateMachine.reset()
                    activeKey = null
                    if (key != null) invalidateKey(key)
                    true
                } else {
                    false
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                if (activeKey != null || stateMachine.state != DwellState.IDLE) {
                    cancel()
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    fun drawOverlay(canvas: Canvas) {
        if (stateMachine.state != DwellState.PRESSING) return
        val key = activeKey ?: return
        val progress = stateMachine.progress
        if (progress <= 0f) return

        val density = view.resources.displayMetrics.density
        val strokeWidth = (3.5f * density).coerceAtLeast(3f)
        val cx = view.paddingLeft + key.x + key.width / 2f
        val cy = view.paddingTop + key.y + key.height / 2f
        val radius = (min(key.width, key.height) * 0.42f - strokeWidth).coerceAtLeast(6f * density)

        ringBounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        val accentColor = resolveAccentColor()

        trackPaint.strokeWidth = strokeWidth
        trackPaint.color = Color.argb(
            85,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor),
        )
        progressPaint.strokeWidth = strokeWidth
        progressPaint.color = accentColor

        canvas.drawCircle(cx, cy, radius, trackPaint)
        canvas.drawArc(ringBounds, -90f, progress * 360f, false, progressPaint)
    }

    fun cancel() {
        stopTick()
        val key = activeKey
        stateMachine.onCancel()
        stateMachine.reset()
        activeKey = null
        if (key != null) {
            invalidateKey(key)
        }
    }

    private fun readConfig(): DwellConfig {
        val prefs = DeviceProtectedUtils.getSharedPreferences(view.context)
        val enabled = prefs.getBoolean(Settings.PREF_DWELL_TO_TYPE_ENABLED, Defaults.PREF_DWELL_TO_TYPE_ENABLED)
        val durationMs = prefs.getInt(Settings.PREF_DWELL_DURATION_MS, Defaults.PREF_DWELL_DURATION_MS).toLong()
        val tolerancePx = prefs.getInt(Settings.PREF_DWELL_TOLERANCE_PX, Defaults.PREF_DWELL_TOLERANCE_PX).toFloat()
        return DwellConfig(enabled = enabled, durationMs = durationMs, tolerancePx = tolerancePx).clamped()
    }

    private fun resolveAccentColor(): Int {
        val values = Settings.getValues() ?: return Color.CYAN
        return values.mColors.get(ColorType.GESTURE_TRAIL)
    }

    private fun scheduleTick() {
        if (!tickerRunning) {
            tickerRunning = true
            view.postOnAnimation(tickRunnable)
        }
    }

    private fun stopTick() {
        if (tickerRunning) {
            view.removeCallbacks(tickRunnable)
            tickerRunning = false
        }
    }

    private fun invalidateKey(key: Key) {
        val pad = (8f * view.resources.displayMetrics.density).toInt()
        val left = (view.paddingLeft + key.x - pad).coerceAtLeast(0)
        val top = (view.paddingTop + key.y - pad).coerceAtLeast(0)
        val right = (view.paddingLeft + key.x + key.width + pad).coerceAtMost(view.width)
        val bottom = (view.paddingTop + key.y + key.height + pad).coerceAtMost(view.height)
        if (right > left && bottom > top) {
            view.invalidate(left, top, right, bottom)
        } else {
            view.invalidate()
        }
    }
}

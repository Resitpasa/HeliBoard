package helium314.keyboard.keyboard

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.animation.LinearInterpolator
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.customization.AnimatedBackgroundType
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.KeyAnimationStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class KeyboardAnimationController(private val view: KeyboardView) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val effectPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var animator: ValueAnimator? = null
    private var phase = 0f
    private val particles = mutableListOf<Particle>()
    private val keyEffects = mutableListOf<KeyEffect>()
    private var lastW = 0
    private var lastH = 0

    private data class Particle(var x: Float, var y: Float, var r: Float, var vx: Float, var vy: Float, var alpha: Int)
    private data class KeyEffect(
        val style: String,
        val cx: Float,
        val cy: Float,
        val maxR: Float,
        val startMs: Long,
        val durationMs: Long,
        val intensity: Int
    )

    fun onAttached() { ensureAnimator() }
    fun onDetached() { animator?.cancel(); animator = null }
    fun onVisibilityChanged(visible: Boolean) { if (visible) ensureAnimator() else animator?.cancel() }

    private fun prefs() = DeviceProtectedUtils.getSharedPreferences(view.context)

    private fun ensureAnimator() {
        val ctx = view.context
        val shouldRun = CustomizationManager.shouldAnimateBackground(ctx) || keyEffects.isNotEmpty()
        if (!shouldRun) {
            if (keyEffects.isEmpty()) { animator?.cancel(); animator = null }
            return
        }
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase += 0.008f * speedFactor()
                if (phase > 10000f) phase = 0f
                updateParticles()
                pruneEffects()
                if (!CustomizationManager.shouldAnimateBackground(ctx) && keyEffects.isEmpty()) {
                    cancel(); animator = null
                }
                view.invalidate()
            }
            start()
        }
    }

    private fun speedFactor(): Float {
        val ctx = view.context
        val s = CustomizationManager.effectiveInt(ctx, Settings.PREF_ANIMATED_BACKGROUND_SPEED, Defaults.PREF_ANIMATED_BACKGROUND_SPEED)
        return (s.coerceIn(0, 100) / 35f).coerceAtLeast(0.2f)
    }

    private fun intensityFactor(): Float {
        val ctx = view.context
        val s = CustomizationManager.effectiveInt(ctx, Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, Defaults.PREF_ANIMATED_BACKGROUND_INTENSITY)
        return (s.coerceIn(0, 100) / 50f).coerceAtLeast(0.2f)
    }

    private fun ensureParticles(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == lastW && h == lastH && particles.isNotEmpty()) return
        lastW = w; lastH = h
        particles.clear()
        val count = (18 + (intensityFactor() * 18)).toInt().coerceIn(10, 40)
        val rnd = Random(1234)
        repeat(count) {
            particles.add(
                Particle(
                    x = rnd.nextFloat() * w,
                    y = rnd.nextFloat() * h,
                    r = (6f + rnd.nextFloat() * 18f) * (0.7f + intensityFactor() * 0.4f),
                    vx = (-0.6f + rnd.nextFloat() * 1.2f) * (0.5f + speedFactor() * 0.4f),
                    vy = (-0.4f + rnd.nextFloat() * 0.8f) * (0.5f + speedFactor() * 0.4f),
                    alpha = (35 + rnd.nextInt(70)).coerceIn(20, 120)
                )
            )
        }
    }

    private fun updateParticles() {
        if (lastW <= 0 || lastH <= 0) return
        for (p in particles) {
            p.x += p.vx
            p.y += p.vy
            if (p.x < -30f) p.x = lastW + 30f
            if (p.x > lastW + 30f) p.x = -30f
            if (p.y < -30f) p.y = lastH + 30f
            if (p.y > lastH + 30f) p.y = -30f
        }
    }

    fun onKeyPressed(key: Key) {
        val ctx = view.context
        if (!CustomizationManager.shouldAnimateKeys(ctx)) return
        val style = CustomizationManager.effectiveString(ctx, Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE)
        if (style == KeyAnimationStyle.NONE) return
        val intensity = CustomizationManager.effectiveInt(ctx, Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, Defaults.PREF_KEY_PRESS_ANIMATION_INTENSITY)
        val speed = CustomizationManager.effectiveInt(ctx, Settings.PREF_KEY_PRESS_ANIMATION_SPEED, Defaults.PREF_KEY_PRESS_ANIMATION_SPEED)
        val cx = key.x + key.drawWidth / 2f
        val cy = key.y + key.height / 2f
        val maxR = max(key.drawWidth, key.height) * (0.7f + intensity.coerceIn(0, 100) / 120f)
        val duration = (420 - speed.coerceIn(0, 100) * 2).toLong().coerceIn(120L, 420L)
        keyEffects.add(KeyEffect(style, cx, cy, maxR, System.currentTimeMillis(), duration, intensity))
        if (keyEffects.size > 20) keyEffects.removeAt(0)
        ensureAnimator()
        view.invalidate()
    }

    private fun pruneEffects() {
        val now = System.currentTimeMillis()
        keyEffects.removeAll { now - it.startMs > it.durationMs }
    }

    fun drawBackground(canvas: Canvas, width: Int, height: Int) {
        val ctx = view.context
        if (!CustomizationManager.shouldAnimateBackground(ctx)) return
        val type = CustomizationManager.effectiveString(ctx, Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE)
        when (type) {
            AnimatedBackgroundType.GRADIENT -> drawGradient(canvas, width, height)
            AnimatedBackgroundType.PARTICLES -> drawParticles(canvas, width, height)
            AnimatedBackgroundType.IMAGE_LOOP -> drawGradient(canvas, width, height) // fallback (image decode handled separately where available)
            else -> {}
        }
    }

    private fun drawGradient(canvas: Canvas, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val t = phase
        val shift = ((kotlin.math.sin(t.toDouble()) + 1.0) / 2.0).toFloat()
        val shift2 = ((kotlin.math.cos((t * 0.8f).toDouble()) + 1.0) / 2.0).toFloat()
        val c1 = blend(0xFF5B86E5.toInt(), 0xFF36D1DC.toInt(), shift)
        val c2 = blend(0xFF7F00FF.toInt(), 0xFFE100FF.toInt(), shift2)
        val c3 = blend(0xFF00C6FF.toInt(), 0xFF0072FF.toInt(), 1f - shift)
        bgPaint.shader = LinearGradient(
            -w * shift, 0f, w * (1f + shift2), h.toFloat(),
            intArrayOf(c1, c2, c3),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        bgPaint.alpha = (35 + 90 * intensityFactor()).toInt().coerceIn(25, 140)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        bgPaint.shader = null
    }

    private fun drawParticles(canvas: Canvas, w: Int, h: Int) {
        drawGradient(canvas, w, h)
        ensureParticles(w, h)
        val base = (intensityFactor() * 1.2f).coerceAtLeast(0.4f)
        for (p in particles) {
            effectPaint.style = Paint.Style.FILL
            effectPaint.color = Color.argb((p.alpha * base).toInt().coerceIn(15, 160), 255, 255, 255)
            canvas.drawCircle(p.x, p.y, p.r, effectPaint)
            effectPaint.color = Color.argb((p.alpha * base * 0.6f).toInt().coerceIn(10, 120), 120, 220, 255)
            canvas.drawCircle(p.x - p.r * 0.2f, p.y - p.r * 0.2f, p.r * 0.45f, effectPaint)
        }
    }

    fun drawKeyEffects(canvas: Canvas) {
        if (keyEffects.isEmpty()) return
        val now = System.currentTimeMillis()
        for (e in keyEffects.toList()) {
            val t = ((now - e.startMs).toFloat() / e.durationMs).coerceIn(0f, 1f)
            val inv = 1f - t
            when (e.style) {
                KeyAnimationStyle.RIPPLE -> {
                    effectPaint.style = Paint.Style.STROKE
                    effectPaint.strokeWidth = 3f + 2f * inv
                    effectPaint.color = Color.argb((120 * inv).toInt(), 120, 220, 255)
                    canvas.drawCircle(e.cx, e.cy, e.maxR * (0.2f + 0.9f * t), effectPaint)
                }
                KeyAnimationStyle.NEON_GLOW -> {
                    effectPaint.style = Paint.Style.FILL
                    effectPaint.shader = RadialGradient(e.cx, e.cy, e.maxR * (0.5f + 0.6f * t),
                        intArrayOf(Color.argb((120 * inv).toInt(), 90, 255, 200), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                    canvas.drawCircle(e.cx, e.cy, e.maxR, effectPaint)
                    effectPaint.shader = null
                }
                KeyAnimationStyle.SCALE_BOUNCE -> {
                    effectPaint.style = Paint.Style.STROKE
                    effectPaint.strokeWidth = 4f
                    val s = 0.6f + 0.5f * (1f - kotlin.math.abs(0.5f - t) * 2f)
                    effectPaint.color = Color.argb((110 * inv).toInt(), 255, 255, 255)
                    canvas.drawCircle(e.cx, e.cy, e.maxR * s * 0.45f, effectPaint)
                }
                KeyAnimationStyle.FADE_WAVE -> {
                    effectPaint.style = Paint.Style.FILL
                    val alpha = (90 * inv).toInt()
                    effectPaint.color = Color.argb(alpha, 255, 255, 255)
                    canvas.drawCircle(e.cx, e.cy, e.maxR * (0.35f + 0.7f * t), effectPaint)
                }
                KeyAnimationStyle.WAVE -> {
                    effectPaint.style = Paint.Style.STROKE
                    effectPaint.strokeWidth = 2.5f
                    for (i in 0..2) {
                        val tt = (t - i * 0.08f).coerceIn(0f, 1f)
                        effectPaint.color = Color.argb((90 * (1f - tt)).toInt().coerceAtLeast(0), 100, 200, 255)
                        canvas.drawCircle(e.cx, e.cy, e.maxR * (0.2f + tt), effectPaint)
                    }
                }
            }
        }
    }

    private fun blend(c1: Int, c2: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val ir = 1f - r
        val a = (Color.alpha(c1) * ir + Color.alpha(c2) * r).toInt()
        val red = (Color.red(c1) * ir + Color.red(c2) * r).toInt()
        val g = (Color.green(c1) * ir + Color.green(c2) * r).toInt()
        val b = (Color.blue(c1) * ir + Color.blue(c2) * r).toInt()
        return Color.argb(a, red, g, b)
    }
}

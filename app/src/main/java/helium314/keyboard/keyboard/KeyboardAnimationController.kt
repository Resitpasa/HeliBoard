package helium314.keyboard.keyboard

import android.animation.ValueAnimator
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.animation.LinearInterpolator
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.customization.AnimatedBackgroundType
import helium314.keyboard.latin.utils.customization.AnimationConfig
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.KeyAnimationStyle
import kotlin.math.max
import kotlin.random.Random

/**
 * Draws optional animated backgrounds and key press effects.
 *
 * All settings come from a cached [AnimationConfig] snapshot: no SharedPreferences or per-app
 * profile lookups happen while drawing. The shader is reused and animation is capped at 30 fps
 * when only the background is active, so the keyboard stays responsive with default settings.
 */
class KeyboardAnimationController(private val view: KeyboardView) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val effectPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradientMatrix = Matrix()
    private var gradientShader: LinearGradient? = null
    private var shaderWidth = 0
    private var shaderHeight = 0
    private var gifMovie: Movie? = null
    private var gifPath: String = ""
    private var rgbShader: LinearGradient? = null
    private var rgbWidth = 0
    private var rgbHeight = 0

    private var config: AnimationConfig = CustomizationManager.getAnimationConfig(view.context)
    private var configDirty = false
    private var prefsRegistered = false
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> configDirty = true }

    private var animator: ValueAnimator? = null
    private var phase = 0f
    private var lastFrameMs = 0L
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
    )

    fun onAttached() {
        registerPrefsListener()
        refreshConfig()
        ensureAnimator()
    }

    fun onDetached() {
        unregisterPrefsListener()
        animator?.cancel()
        animator = null
    }

    fun onVisibilityChanged(visible: Boolean) {
        if (!visible) {
            animator?.cancel()
            animator = null
            return
        }
        refreshConfig()
        ensureAnimator()
    }

    private fun registerPrefsListener() {
        if (prefsRegistered) return
        DeviceProtectedUtils.getSharedPreferences(view.context)
            .registerOnSharedPreferenceChangeListener(prefsListener)
        prefsRegistered = true
    }

    private fun unregisterPrefsListener() {
        if (!prefsRegistered) return
        DeviceProtectedUtils.getSharedPreferences(view.context)
            .unregisterOnSharedPreferenceChangeListener(prefsListener)
        prefsRegistered = false
    }

    private fun refreshConfig() {
        if (!configDirty) return
        config = CustomizationManager.getAnimationConfig(view.context)
        configDirty = false
        gradientShader = null
        gifMovie = null
        gifPath = ""
        rgbShader = null
    }

    private fun ensureAnimator() {
        refreshConfig()
        val shouldRun = config.backgroundEnabled || (config.keyRgbEnabled && !config.keyRgbStatic) || keyEffects.isNotEmpty()
        if (!shouldRun) {
            animator?.cancel()
            animator = null
            return
        }
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                // 30 fps for a plain background, 60 fps only while short key effects are active.
                val interval = if (keyEffects.isEmpty()) 33L else 16L
                val now = SystemClock.elapsedRealtime()
                if (now - lastFrameMs < interval) return@addUpdateListener
                lastFrameMs = now
                refreshConfig()
                phase += 0.006f * speedFactor()
                if (phase > 2f) phase -= 2f
                if (config.backgroundEnabled && (config.backgroundType == AnimatedBackgroundType.PARTICLES
                        || config.backgroundType == AnimatedBackgroundType.STARS))
                    updateParticles()
                pruneEffects()
                if (!config.backgroundEnabled && (!config.keyRgbEnabled || config.keyRgbStatic) && keyEffects.isEmpty()) {
                    cancel()
                    animator = null
                    return@addUpdateListener
                }
                view.invalidate()
            }
            start()
        }
    }

    private fun speedFactor(): Float = (config.backgroundSpeed.coerceIn(0, 100) / 35f).coerceAtLeast(0.2f)

    private fun intensityFactor(): Float = (config.backgroundIntensity.coerceIn(0, 100) / 50f).coerceAtLeast(0.2f)

    private fun ensureParticles(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == lastW && h == lastH && particles.isNotEmpty()) return
        lastW = w
        lastH = h
        particles.clear()
        val count = (8 + intensityFactor() * 10).toInt().coerceIn(6, 20)
        val rnd = Random(1234)
        repeat(count) {
            particles.add(
                Particle(
                    x = rnd.nextFloat() * w,
                    y = rnd.nextFloat() * h,
                    r = (5f + rnd.nextFloat() * 14f) * (0.7f + intensityFactor() * 0.4f),
                    vx = (-0.5f + rnd.nextFloat()) * (0.5f + speedFactor() * 0.4f),
                    vy = (-0.4f + rnd.nextFloat() * 0.8f) * (0.5f + speedFactor() * 0.4f),
                    alpha = (30 + rnd.nextInt(50)).coerceIn(20, 90),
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
        refreshConfig()
        if (!config.keyEffectsEnabled) return
        if (config.keyAnimationStyle == KeyAnimationStyle.NONE) return
        val intensity = config.keyIntensity.coerceIn(0, 100)
        val cx = key.x + key.drawWidth / 2f
        val cy = key.y + key.height / 2f
        val maxR = max(key.drawWidth, key.height) * (0.7f + intensity / 120f)
        val duration = (420 - config.keySpeed.coerceIn(0, 100) * 2).toLong().coerceIn(120L, 420L)
        if (keyEffects.size >= 8) keyEffects.removeAt(0)
        keyEffects.add(KeyEffect(config.keyAnimationStyle, cx, cy, maxR, SystemClock.elapsedRealtime(), duration))
        ensureAnimator()
        view.invalidate()
    }

    private fun pruneEffects() {
        val now = SystemClock.elapsedRealtime()
        keyEffects.removeAll { now - it.startMs > it.durationMs }
    }

    fun drawBackground(canvas: Canvas, width: Int, height: Int) {
        refreshConfig()
        if (!config.backgroundEnabled) return
        when (config.backgroundType) {
            AnimatedBackgroundType.GRADIENT -> drawGradient(canvas, width, height)
            AnimatedBackgroundType.PARTICLES, AnimatedBackgroundType.STARS -> drawParticles(canvas, width, height)
            AnimatedBackgroundType.GIF -> if (!drawGif(canvas, width, height)) drawGradient(canvas, width, height)
            AnimatedBackgroundType.IMAGE_LOOP -> drawGradient(canvas, width, height) // safe lightweight fallback
            else -> {}
        }
        val dim = config.backgroundDim.coerceIn(0, 100)
        if (dim > 0) {
            bgPaint.shader = null
            bgPaint.style = Paint.Style.FILL
            bgPaint.color = Color.argb((dim * 1.8f).toInt().coerceIn(0, 180), 0, 0, 0)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        }
    }

    @Suppress("DEPRECATION")
    private fun drawGif(canvas: Canvas, w: Int, h: Int): Boolean {
        val rawPath = config.backgroundUri
        if (rawPath.isBlank()) return false
        val path = rawPath.removePrefix("file://")
        return try {
            if (gifPath != path) {
                gifPath = path
                gifMovie = Movie.decodeFile(path)
            }
            val movie = gifMovie ?: return false
            val mw = movie.width()
            val mh = movie.height()
            if (mw <= 0 || mh <= 0) return false
            val duration = movie.duration().takeIf { it > 0 } ?: 1000
            val speed = (config.backgroundSpeed.coerceIn(0, 100) / 35f).coerceAtLeast(0.2f)
            movie.setTime(((SystemClock.uptimeMillis() * speed) % duration).toInt())
            val scale = max(w.toFloat() / mw, h.toFloat() / mh)
            val dx = (w - mw * scale) / 2f
            val dy = (h - mh * scale) / 2f
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)
            movie.draw(canvas, 0f, 0f)
            canvas.restore()
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Optional rainbow/RGB tint overlay controlled from customization settings. */
    fun drawRgbOverlay(canvas: Canvas, w: Int, h: Int) {
        refreshConfig()
        if (!config.keyRgbEnabled || w <= 0 || h <= 0) return
        var shader = rgbShader
        if (shader == null || rgbWidth != w || rgbHeight != h) {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), 0f,
                intArrayOf(
                    0xFFFF4D4D.toInt(), 0xFFFFC24D.toInt(), 0xFF5CE65C.toInt(),
                    0xFF4DC3FF.toInt(), 0xFF8E6BFF.toInt(), 0xFFFF4D4D.toInt(),
                ),
                null, Shader.TileMode.MIRROR,
            )
            rgbShader = shader
            rgbWidth = w
            rgbHeight = h
        }
        val speed = if (config.keyRgbStatic) 0f else (config.keyRgbSpeed.coerceIn(0, 100) / 50f).coerceAtLeast(0.1f)
        gradientMatrix.reset()
        gradientMatrix.postTranslate(if (config.keyRgbStatic) 0f else phase * w * 0.5f * speed, 0f)
        shader.setLocalMatrix(gradientMatrix)
        effectPaint.shader = shader
        effectPaint.style = Paint.Style.FILL
        effectPaint.alpha = 38
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), effectPaint)
        effectPaint.shader = null
    }

    private fun drawGradient(canvas: Canvas, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        var shader = gradientShader
        if (shader == null || shaderWidth != w || shaderHeight != h) {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF5B86E5.toInt(), 0xFF36D1DC.toInt(), 0xFF7F00FF.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.MIRROR,
            )
            gradientShader = shader
            shaderWidth = w
            shaderHeight = h
        }
        gradientMatrix.reset()
        gradientMatrix.postTranslate(phase * w * 0.5f, 0f)
        shader.setLocalMatrix(gradientMatrix)
        bgPaint.shader = shader
        bgPaint.alpha = (30 + 70 * intensityFactor()).toInt().coerceIn(20, 100)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        bgPaint.shader = null
    }

    private fun drawParticles(canvas: Canvas, w: Int, h: Int) {
        drawGradient(canvas, w, h)
        ensureParticles(w, h)
        val base = intensityFactor().coerceAtMost(1.2f)
        for (p in particles) {
            effectPaint.style = Paint.Style.FILL
            effectPaint.color = Color.argb((p.alpha * base).toInt().coerceIn(15, 120), 255, 255, 255)
            canvas.drawCircle(p.x, p.y, p.r, effectPaint)
        }
    }

    fun drawKeyEffects(canvas: Canvas) {
        if (keyEffects.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        for (i in keyEffects.indices) {
            val e = keyEffects[i]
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
                    effectPaint.shader = RadialGradient(
                        e.cx, e.cy, e.maxR * (0.5f + 0.6f * t),
                        intArrayOf(Color.argb((120 * inv).toInt(), 90, 255, 200), Color.TRANSPARENT),
                        null, Shader.TileMode.CLAMP,
                    )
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
                    effectPaint.color = Color.argb((90 * inv).toInt(), 255, 255, 255)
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
                KeyAnimationStyle.PARTICLE_BURST -> {
                    effectPaint.style = Paint.Style.FILL
                    val count = 10
                    val dist = e.maxR * (0.25f + 0.85f * t)
                    for (i in 0 until count) {
                        val angle = (Math.PI * 2 * i / count).toFloat()
                        val px = e.cx + kotlin.math.cos(angle) * dist
                        val py = e.cy + kotlin.math.sin(angle) * dist
                        val pr = (e.maxR * 0.07f) * inv + 1.5f
                        val col = when (i % 3) {
                            0 -> Color.rgb(255, 190, 80)
                            1 -> Color.rgb(110, 210, 255)
                            else -> Color.rgb(190, 140, 255)
                        }
                        effectPaint.color = Color.argb((200 * inv).toInt().coerceIn(0, 255), Color.red(col), Color.green(col), Color.blue(col))
                        canvas.drawCircle(px, py, pr, effectPaint)
                    }
                }
                KeyAnimationStyle.DEPTH_3D -> {
                    effectPaint.style = Paint.Style.STROKE
                    effectPaint.strokeWidth = 5f
                    val depth = e.maxR * 0.08f * inv
                    effectPaint.color = Color.argb((170 * inv).toInt().coerceIn(0, 255), 0, 0, 0)
                    canvas.drawRoundRect(
                        e.cx - e.maxR * 0.45f, e.cy - e.maxR * 0.35f + depth,
                        e.cx + e.maxR * 0.45f, e.cy + e.maxR * 0.35f + depth,
                        18f, 18f, effectPaint
                    )
                    effectPaint.color = Color.argb((130 * inv).toInt().coerceIn(0, 255), 255, 255, 255)
                    canvas.drawRoundRect(
                        e.cx - e.maxR * 0.45f, e.cy - e.maxR * 0.35f,
                        e.cx + e.maxR * 0.45f, e.cy + e.maxR * 0.35f,
                        18f, 18f, effectPaint
                    )
                }
            }
        }
    }
}

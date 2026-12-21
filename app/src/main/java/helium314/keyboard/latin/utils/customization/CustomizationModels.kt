package helium314.keyboard.latin.utils.customization

import kotlinx.serialization.Serializable

@Serializable
data class PerAppProfile(
    val packageName: String = "",
    val enabled: Boolean = true,
    val themeColors: String? = null, // Settings.PREF_THEME_COLORS value or null = no override
    val themeColorsNight: String? = null,
    val toolbarKeysPref: String? = null,
    val pinnedToolbarKeysPref: String? = null,
    val clipboardToolbarKeysPref: String? = null,
    val keyAnimationStyle: String? = null,
    val keyAnimationIntensity: Int? = null,
    val keyAnimationSpeed: Int? = null,
    val animatedBackgroundEnabled: Boolean? = null,
    val animatedBackgroundType: String? = null,
    val animatedBackgroundSpeed: Int? = null,
    val animatedBackgroundIntensity: Int? = null,
    val animatedBackgroundUri: String? = null,
)

@Serializable
data class MacroAction(
    val id: String,
    val name: String,
    val type: String = "text", // text, clipboard, ai_prompt, key_sequence
    val value: String = "",
)

object MacroActionType {
    const val TEXT = "text"
    const val CLIPBOARD = "clipboard"
    const val AI_PROMPT = "ai_prompt"
    const val KEY_SEQUENCE = "key_sequence"
}

object KeyAnimationStyle {
    const val RIPPLE = "ripple"
    const val NEON_GLOW = "neon_glow"
    const val SCALE_BOUNCE = "scale_bounce"
    const val FADE_WAVE = "fade_wave"
    const val WAVE = "wave"
    const val PARTICLE_BURST = "particle_burst"
    const val DEPTH_3D = "depth_3d"
    const val NONE = "none"
    val ALL = listOf(RIPPLE, NEON_GLOW, SCALE_BOUNCE, FADE_WAVE, WAVE, PARTICLE_BURST, DEPTH_3D, NONE)
}

object AnimatedBackgroundType {
    const val GRADIENT = "gradient"
    const val PARTICLES = "particles"
    const val STARS = "stars"
    const val GIF = "gif"
    const val IMAGE_LOOP = "image_loop"
    const val NONE = "none"
    val ALL = listOf(GRADIENT, PARTICLES, STARS, GIF, IMAGE_LOOP, NONE)
}

object GestureAction {
    const val NONE = "none"
    const val CURSOR_LEFT = "cursor_left"
    const val CURSOR_RIGHT = "cursor_right"
    const val CURSOR_UP = "cursor_up"
    const val CURSOR_DOWN = "cursor_down"
    const val SELECT_ALL = "select_all"
    const val UNDO = "undo"
    const val REDO = "redo"
    const val OPEN_CLIPBOARD = "open_clipboard"
    const val OPEN_AI = "open_ai"
    const val DELETE_WORD = "delete_word"
    const val HOME = "home"
    const val END = "end"
    val ALL = listOf(
        NONE, CURSOR_LEFT, CURSOR_RIGHT, CURSOR_UP, CURSOR_DOWN,
        SELECT_ALL, UNDO, REDO, OPEN_CLIPBOARD, OPEN_AI, DELETE_WORD, HOME, END
    )
}

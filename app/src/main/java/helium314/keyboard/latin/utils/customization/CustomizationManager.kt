package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.content.SharedPreferences
import android.os.PowerManager
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Immutable snapshot used by the drawing code, so no preference lookups happen per frame. */
data class AnimationConfig(
    val backgroundEnabled: Boolean,
    val keyEffectsEnabled: Boolean,
    val backgroundType: String,
    val backgroundSpeed: Int,
    val backgroundIntensity: Int,
    val keyAnimationStyle: String,
    val keyIntensity: Int,
    val keySpeed: Int,
    val backgroundUri: String = "",
    val keyRgbEnabled: Boolean = false,
    val keyRgbSpeed: Int = 50,
    val keyRgbStatic: Boolean = false,
    val glassModeEnabled: Boolean = false,
    val glassBlur: Int = 20,
    val glassAlpha: Int = 45,
    val keyboardTransparency: Int = 0,
    val backgroundDim: Int = 20,
    val backgroundBlur: Int = 0,
)

object CustomizationManager {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val activePackageRef = AtomicReference<String?>(null)
    @Volatile private var appContext: Context? = null

    private data class ProfileCache(val key: String, val profile: PerAppProfile?)

    private val profileCache = AtomicReference<ProfileCache?>(null)
    private val animationConfigCache = AtomicReference<AnimationConfig?>(null)
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val cachedPreferenceKeys = setOf(
        Settings.PREF_PER_APP_PROFILES_ENABLED,
        Settings.PREF_PER_APP_PROFILES_JSON,
        Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED,
        Settings.PREF_ANIMATED_BACKGROUND_ENABLED,
        Settings.PREF_ANIMATED_BACKGROUND_TYPE,
        Settings.PREF_ANIMATED_BACKGROUND_SPEED,
        Settings.PREF_ANIMATED_BACKGROUND_INTENSITY,
        Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER,
        Settings.PREF_KEY_PRESS_ANIMATION_STYLE,
        Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY,
        Settings.PREF_KEY_PRESS_ANIMATION_SPEED,
        Settings.PREF_AUTO_PALETTE_ENABLED,
        Settings.PREF_KEY_SHAPE,
        Settings.PREF_KEY_RGB_ENABLED,
        Settings.PREF_KEY_RGB_SPEED,
        Settings.PREF_GLASS_MODE_ENABLED,
        Settings.PREF_GLASS_BLUR,
        Settings.PREF_GLASS_ALPHA,
        Settings.PREF_KEYBOARD_TRANSPARENCY,
        Settings.PREF_BACKGROUND_DIM,
        Settings.PREF_BACKGROUND_BLUR,
        Settings.PREF_BATTERY_MODE_ENABLED,
        Settings.PREF_GAME_MODE_ENABLED,
        Settings.PREF_POWER_AUTO_LOW_BATTERY,
        Settings.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
        Settings.PREF_POWER_GAME_PACKAGES,
    )

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (prefsListener != null) return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in cachedPreferenceKeys) invalidateCaches()
        }
        prefsListener = listener
        DeviceProtectedUtils.getSharedPreferences(ctx).registerOnSharedPreferenceChangeListener(listener)
    }

    fun contextOrNull(): Context? = appContext

    fun setActivePackage(packageName: String?) {
        if (activePackageRef.getAndSet(packageName) != packageName) invalidateCaches()
    }

    fun getActivePackage(): String? = activePackageRef.get()

    /** Invalidates cached customization values and requests a live keyboard theme refresh. */
    fun refresh(context: Context) {
        appContext = context.applicationContext
        invalidateCaches()
        runCatching { helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    }

    private fun invalidateCaches() {
        profileCache.set(null)
        animationConfigCache.set(null)
    }

    fun getProfiles(context: Context? = appContext): MutableList<PerAppProfile> {
        val c = context ?: return mutableListOf()
        val raw = DeviceProtectedUtils.getSharedPreferences(c)
            .getString(Settings.PREF_PER_APP_PROFILES_JSON, Defaults.PREF_PER_APP_PROFILES_JSON).orEmpty()
        return runCatching { json.decodeFromString(ListSerializer(PerAppProfile.serializer()), raw).toMutableList() }
            .getOrElse { mutableListOf() }
    }

    fun saveProfiles(context: Context, profiles: List<PerAppProfile>) {
        DeviceProtectedUtils.getSharedPreferences(context).edit()
            .putString(Settings.PREF_PER_APP_PROFILES_JSON, json.encodeToString(ListSerializer(PerAppProfile.serializer()), profiles))
            .apply()
        invalidateCaches()
    }

    /** Cache key also contains the raw JSON, so an edit from the settings UI cannot leave a stale profile. */
    fun getProfileForPackage(context: Context?, packageName: String?): PerAppProfile? {
        val c = context ?: return null
        if (packageName.isNullOrBlank()) return null
        val prefs = DeviceProtectedUtils.getSharedPreferences(c)
        if (!prefs.getBoolean(Settings.PREF_PER_APP_PROFILES_ENABLED, Defaults.PREF_PER_APP_PROFILES_ENABLED)) return null
        val raw = prefs.getString(Settings.PREF_PER_APP_PROFILES_JSON, Defaults.PREF_PER_APP_PROFILES_JSON).orEmpty()
        val key = "$packageName\n$raw"
        profileCache.get()?.let { if (it.key == key) return it.profile }
        val profile = runCatching { json.decodeFromString(ListSerializer(PerAppProfile.serializer()), raw) }
            .getOrNull()
            ?.firstOrNull { it.enabled && it.packageName == packageName }
        profileCache.set(ProfileCache(key, profile))
        return profile
    }

    fun activeProfile(context: Context? = appContext): PerAppProfile? = getProfileForPackage(context, getActivePackage())

    fun upsertProfile(context: Context, profile: PerAppProfile) {
        val list = getProfiles(context)
        val idx = list.indexOfFirst { it.packageName == profile.packageName }
        if (idx >= 0) list[idx] = profile else list.add(profile)
        saveProfiles(context, list)
    }

    fun removeProfile(context: Context, packageName: String) {
        saveProfiles(context, getProfiles(context).filterNot { it.packageName == packageName })
    }

    fun getMacros(context: Context): MutableList<MacroAction> {
        val raw = DeviceProtectedUtils.getSharedPreferences(context).getString(Settings.PREF_MACROS_JSON, Defaults.PREF_MACROS_JSON).orEmpty()
        return runCatching { json.decodeFromString(ListSerializer(MacroAction.serializer()), raw).toMutableList() }
            .getOrElse { mutableListOf() }
    }

    fun saveMacros(context: Context, macros: List<MacroAction>) {
        DeviceProtectedUtils.getSharedPreferences(context).edit().putString(Settings.PREF_MACROS_JSON, json.encodeToString(ListSerializer(MacroAction.serializer()), macros)).apply()
    }

    fun addOrUpdateMacro(context: Context, macro: MacroAction) {
        val list = getMacros(context)
        val idx = list.indexOfFirst { it.id == macro.id }
        if (idx >= 0) list[idx] = macro else list.add(macro)
        saveMacros(context, list)
    }

    fun deleteMacro(context: Context, id: String) {
        saveMacros(context, getMacros(context).filterNot { it.id == id })
    }

    fun newMacroId(): String = UUID.randomUUID().toString()

    // --- Preset themes downloaded from the remote theme repository ---
    private const val PREF_APPLIED_PRESET_THEME_ID = "applied_preset_theme_id"
    private const val PREF_APPLIED_PRESET_THEME_NAME = "applied_preset_theme_name"
    private const val PREF_APPLIED_PRESET_THEME_COLORS = "applied_preset_theme_colors"
    private const val PREF_APPLIED_PRESET_THEME_IMAGE = "applied_preset_theme_image"

    fun saveAppliedPresetTheme(
        context: Context,
        themeId: String,
        themeName: String,
        colorsJson: String,
        imagePath: String,
    ) {
        DeviceProtectedUtils.getSharedPreferences(context).edit()
            .putString(PREF_APPLIED_PRESET_THEME_ID, themeId)
            .putString(PREF_APPLIED_PRESET_THEME_NAME, themeName)
            .putString(PREF_APPLIED_PRESET_THEME_COLORS, colorsJson)
            .putString(PREF_APPLIED_PRESET_THEME_IMAGE, imagePath)
            .apply()
    }

    data class AppliedPresetState(val id: String?, val name: String?, val colors: String?, val image: String?)

    fun getAppliedPresetState(context: Context): AppliedPresetState {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        return AppliedPresetState(
            prefs.getString(PREF_APPLIED_PRESET_THEME_ID, null),
            prefs.getString(PREF_APPLIED_PRESET_THEME_NAME, null),
            prefs.getString(PREF_APPLIED_PRESET_THEME_COLORS, null),
            prefs.getString(PREF_APPLIED_PRESET_THEME_IMAGE, null),
        )
    }

    fun restoreAppliedPresetState(context: Context, state: AppliedPresetState) {
        val editor = DeviceProtectedUtils.getSharedPreferences(context).edit()
        fun put(key: String, value: String?) {
            if (value == null) editor.remove(key) else editor.putString(key, value)
        }
        put(PREF_APPLIED_PRESET_THEME_ID, state.id)
        put(PREF_APPLIED_PRESET_THEME_NAME, state.name)
        put(PREF_APPLIED_PRESET_THEME_COLORS, state.colors)
        put(PREF_APPLIED_PRESET_THEME_IMAGE, state.image)
        editor.apply()
    }

    fun getAppliedPresetThemeId(context: Context): String? =
        DeviceProtectedUtils.getSharedPreferences(context).getString(PREF_APPLIED_PRESET_THEME_ID, null)

    fun getAppliedPresetThemeName(context: Context): String? =
        DeviceProtectedUtils.getSharedPreferences(context).getString(PREF_APPLIED_PRESET_THEME_NAME, null)

    fun effectiveToolbarPref(prefKey: String, default: String): String {
        val c = appContext ?: return default
        val p = activeProfile(c) ?: return DeviceProtectedUtils.getSharedPreferences(c).getString(prefKey, default) ?: default
        val v = when (prefKey) {
            Settings.PREF_TOOLBAR_KEYS -> p.toolbarKeysPref
            Settings.PREF_PINNED_TOOLBAR_KEYS -> p.pinnedToolbarKeysPref
            Settings.PREF_CLIPBOARD_TOOLBAR_KEYS -> p.clipboardToolbarKeysPref
            else -> null
        }
        return v ?: (DeviceProtectedUtils.getSharedPreferences(c).getString(prefKey, default) ?: default)
    }

    fun effectiveString(context: Context, key: String, def: String): String {
        val p = activeProfile(context)
        val v = when (key) {
            Settings.PREF_KEY_PRESS_ANIMATION_STYLE -> p?.keyAnimationStyle
            Settings.PREF_ANIMATED_BACKGROUND_TYPE -> p?.animatedBackgroundType
            Settings.PREF_ANIMATED_BACKGROUND_URI -> p?.animatedBackgroundUri
            Settings.PREF_THEME_COLORS -> p?.themeColors
            Settings.PREF_THEME_COLORS_NIGHT -> p?.themeColorsNight
            else -> null
        }
        return v ?: DeviceProtectedUtils.getSharedPreferences(context).getString(key, def).orEmpty().ifEmpty { def }
    }

    fun effectiveBool(context: Context, key: String, def: Boolean): Boolean {
        val p = activeProfile(context)
        val v = when (key) {
            Settings.PREF_ANIMATED_BACKGROUND_ENABLED -> p?.animatedBackgroundEnabled
            else -> null
        }
        return v ?: DeviceProtectedUtils.getSharedPreferences(context).getBoolean(key, def)
    }

    fun effectiveInt(context: Context, key: String, def: Int): Int {
        val p = activeProfile(context)
        val v = when (key) {
            Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY -> p?.keyAnimationIntensity
            Settings.PREF_KEY_PRESS_ANIMATION_SPEED -> p?.keyAnimationSpeed
            Settings.PREF_ANIMATED_BACKGROUND_SPEED -> p?.animatedBackgroundSpeed
            Settings.PREF_ANIMATED_BACKGROUND_INTENSITY -> p?.animatedBackgroundIntensity
            else -> null
        }
        return v ?: DeviceProtectedUtils.getSharedPreferences(context).getInt(key, def)
    }

    fun isBatterySaverActive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isPowerSaveMode == true
    }

    /**
     * Single lookup for all animation settings. Drawing code should use this snapshot instead of
     * calling [effectiveString] / [effectiveInt] for every frame.
     */
    fun getAnimationConfig(context: Context): AnimationConfig {
        animationConfigCache.get()?.let { return it }
        val sp = DeviceProtectedUtils.getSharedPreferences(context)
        val animationsEnabled = sp.getBoolean(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, Defaults.PREF_KEYBOARD_ANIMATIONS_ENABLED)
        val reduceMotion = sp.getBoolean(
            Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER,
            Defaults.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER,
        )
        val lowPower = animationsEnabled && reduceMotion && isBatterySaverActive(context)
        val profile = activeProfile(context)

        fun string(key: String, def: String, override: String?) = override
            ?: sp.getString(key, def).orEmpty().ifEmpty { def }
        fun int(key: String, def: Int, override: Int?) = override ?: sp.getInt(key, def)
        fun bool(key: String, def: Boolean, override: Boolean?) = override ?: sp.getBoolean(key, def)

        val backgroundType = string(Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE, profile?.animatedBackgroundType)
        val backgroundUri = string(Settings.PREF_ANIMATED_BACKGROUND_URI, Defaults.PREF_ANIMATED_BACKGROUND_URI, profile?.animatedBackgroundUri)
        val keyStyle = string(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE, profile?.keyAnimationStyle)
        val baseEffects = helium314.keyboard.latin.utils.power.BaseEffectSettings(
            backgroundEnabled = animationsEnabled && !lowPower
                && bool(Settings.PREF_ANIMATED_BACKGROUND_ENABLED, Defaults.PREF_ANIMATED_BACKGROUND_ENABLED, profile?.animatedBackgroundEnabled)
                && backgroundType != AnimatedBackgroundType.NONE,
            backgroundType = backgroundType,
            keyEffectsEnabled = animationsEnabled && !lowPower && keyStyle != KeyAnimationStyle.NONE,
            keyAnimationStyle = keyStyle,
            keyRgbEnabled = sp.getBoolean(Settings.PREF_KEY_RGB_ENABLED, Defaults.PREF_KEY_RGB_ENABLED),
            keyRgbSpeed = sp.getInt(Settings.PREF_KEY_RGB_SPEED, Defaults.PREF_KEY_RGB_SPEED),
            glassModeEnabled = sp.getBoolean(Settings.PREF_GLASS_MODE_ENABLED, Defaults.PREF_GLASS_MODE_ENABLED),
            glassBlur = sp.getInt(Settings.PREF_GLASS_BLUR, Defaults.PREF_GLASS_BLUR),
            backgroundBlur = sp.getInt(Settings.PREF_BACKGROUND_BLUR, Defaults.PREF_BACKGROUND_BLUR),
        )
        val effective = helium314.keyboard.latin.utils.power.EffectiveSettingsManager.applyOverrides(context, baseEffects)
        val config = AnimationConfig(
            backgroundEnabled = effective.backgroundEnabled,
            keyEffectsEnabled = effective.keyEffectsEnabled,
            backgroundType = effective.backgroundType,
            backgroundSpeed = int(Settings.PREF_ANIMATED_BACKGROUND_SPEED, Defaults.PREF_ANIMATED_BACKGROUND_SPEED, profile?.animatedBackgroundSpeed),
            backgroundIntensity = int(Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, Defaults.PREF_ANIMATED_BACKGROUND_INTENSITY, profile?.animatedBackgroundIntensity),
            keyAnimationStyle = effective.keyAnimationStyle,
            keyIntensity = int(Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, Defaults.PREF_KEY_PRESS_ANIMATION_INTENSITY, profile?.keyAnimationIntensity),
            keySpeed = int(Settings.PREF_KEY_PRESS_ANIMATION_SPEED, Defaults.PREF_KEY_PRESS_ANIMATION_SPEED, profile?.keyAnimationSpeed),
            backgroundUri = backgroundUri,
            keyRgbEnabled = effective.keyRgbEnabled,
            keyRgbSpeed = effective.keyRgbSpeed,
            keyRgbStatic = effective.keyRgbStatic,
            glassModeEnabled = effective.glassModeEnabled,
            glassBlur = effective.glassBlur,
            glassAlpha = sp.getInt(Settings.PREF_GLASS_ALPHA, Defaults.PREF_GLASS_ALPHA),
            keyboardTransparency = sp.getInt(Settings.PREF_KEYBOARD_TRANSPARENCY, Defaults.PREF_KEYBOARD_TRANSPARENCY),
            backgroundDim = sp.getInt(Settings.PREF_BACKGROUND_DIM, Defaults.PREF_BACKGROUND_DIM),
            backgroundBlur = effective.backgroundBlur,
        )
        animationConfigCache.set(config)
        return config
    }

    fun shouldAnimateBackground(context: Context): Boolean = getAnimationConfig(context).backgroundEnabled

    fun shouldAnimateKeys(context: Context): Boolean = getAnimationConfig(context).keyEffectsEnabled
}

package helium314.keyboard.latin.utils.customization

import android.content.Context
import android.os.PowerManager
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

object CustomizationManager {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val activePackageRef = AtomicReference<String?>(null)
    @Volatile private var appContext: Context? = null

    fun init(context: Context) { appContext = context.applicationContext }
    fun contextOrNull(): Context? = appContext

    fun setActivePackage(packageName: String?) { activePackageRef.set(packageName) }
    fun getActivePackage(): String? = activePackageRef.get()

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
    }

    fun getProfileForPackage(context: Context?, packageName: String?): PerAppProfile? {
        val c = context ?: return null
        if (packageName.isNullOrBlank()) return null
        if (!DeviceProtectedUtils.getSharedPreferences(c).getBoolean(Settings.PREF_PER_APP_PROFILES_ENABLED, Defaults.PREF_PER_APP_PROFILES_ENABLED)) return null
        return getProfiles(c).firstOrNull { it.enabled && it.packageName == packageName }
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

    fun shouldAnimateBackground(context: Context): Boolean {
        val sp = DeviceProtectedUtils.getSharedPreferences(context)
        if (!sp.getBoolean(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, Defaults.PREF_KEYBOARD_ANIMATIONS_ENABLED)) return false
        if (!effectiveBool(context, Settings.PREF_ANIMATED_BACKGROUND_ENABLED, Defaults.PREF_ANIMATED_BACKGROUND_ENABLED)) return false
        val reduce = sp.getBoolean(Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER, Defaults.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER)
        if (reduce && isBatterySaverActive(context)) return false
        return effectiveString(context, Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE) != AnimatedBackgroundType.NONE
    }

    fun shouldAnimateKeys(context: Context): Boolean {
        val sp = DeviceProtectedUtils.getSharedPreferences(context)
        if (!sp.getBoolean(Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED, Defaults.PREF_KEYBOARD_ANIMATIONS_ENABLED)) return false
        val style = effectiveString(context, Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE)
        if (style == KeyAnimationStyle.NONE) return false
        val reduce = sp.getBoolean(Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER, Defaults.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER)
        if (reduce && isBatterySaverActive(context)) return false
        return true
    }
}

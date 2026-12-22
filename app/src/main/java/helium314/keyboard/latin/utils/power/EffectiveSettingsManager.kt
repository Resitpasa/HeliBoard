// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.customization.CustomizationManager

/**
 * Single Android entry point for reading effective power/performance overrides.
 * Never writes back to user preferences; disabling a profile restores user values immediately.
 */
object EffectiveSettingsManager {
    private const val BATTERY_CACHE_MS = 10_000L
    @Volatile private var cachedBatteryPercent = 100
    @Volatile private var cachedBatteryAtMs = -BATTERY_CACHE_MS

    fun readBatteryPercent(context: Context): Int {
        val now = SystemClock.elapsedRealtime()
        if (now - cachedBatteryAtMs < BATTERY_CACHE_MS) return cachedBatteryPercent
        val percent = runCatching {
            val intent = context.applicationContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            )
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100) / scale else 100
        }.getOrDefault(100)
        cachedBatteryPercent = percent
        cachedBatteryAtMs = now
        return percent
    }

    fun resolveProfile(context: Context): PowerProfile {
        val sp = DeviceProtectedUtils.getSharedPreferences(context)
        val inputs = PowerModeInputs(
            manualBatteryMode = sp.getBoolean(Settings.PREF_BATTERY_MODE_ENABLED, Defaults.PREF_BATTERY_MODE_ENABLED),
            manualGameMode = sp.getBoolean(Settings.PREF_GAME_MODE_ENABLED, Defaults.PREF_GAME_MODE_ENABLED),
            autoLowBatteryEnabled = sp.getBoolean(Settings.PREF_POWER_AUTO_LOW_BATTERY, Defaults.PREF_POWER_AUTO_LOW_BATTERY),
            batteryPercent = readBatteryPercent(context),
            autoGamePackagesEnabled = sp.getBoolean(
                Settings.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
                Defaults.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
            ),
            activePackage = CustomizationManager.getActivePackage(),
            gamePackages = PowerModeResolver.parsePackageList(
                sp.getString(Settings.PREF_POWER_GAME_PACKAGES, Defaults.PREF_POWER_GAME_PACKAGES)
            ),
        )
        return PowerModeResolver.resolveProfile(inputs)
    }

    fun applyOverrides(
        context: Context,
        base: BaseEffectSettings,
    ): EffectiveEffectSettings = PowerModeResolver.applyOverrides(base, resolveProfile(context))

    fun effectiveSoundVolume(context: Context, baseVolume: Float): Float {
        return PowerModeResolver.applyOverrides(
            BaseEffectSettings(soundVolume = baseVolume),
            resolveProfile(context),
        ).soundVolume
    }

    fun effectiveVibrationDuration(context: Context, baseDurationMs: Int): Int {
        return PowerModeResolver.applyOverrides(
            BaseEffectSettings(vibrationDurationMs = baseDurationMs),
            resolveProfile(context),
        ).vibrationDurationMs
    }

    fun isSimplifiedSuggestions(context: Context): Boolean {
        return resolveProfile(context) == PowerProfile.GAME
    }

    fun shouldRequireAiConfirmation(context: Context): Boolean {
        return resolveProfile(context) != PowerProfile.NORMAL
    }
}

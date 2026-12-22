// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.power

enum class PowerProfile {
    NORMAL,
    BATTERY,
    GAME,
}

data class PowerModeInputs(
    val manualBatteryMode: Boolean = false,
    val manualGameMode: Boolean = false,
    val autoLowBatteryEnabled: Boolean = false,
    val batteryPercent: Int = 100,
    val autoGamePackagesEnabled: Boolean = false,
    val activePackage: String? = null,
    val gamePackages: Set<String> = emptySet(),
)

data class BaseEffectSettings(
    val backgroundEnabled: Boolean = false,
    val backgroundType: String = "none",
    val keyEffectsEnabled: Boolean = false,
    val keyAnimationStyle: String = "none",
    val keyRgbEnabled: Boolean = false,
    val keyRgbSpeed: Int = 50,
    val glassModeEnabled: Boolean = false,
    val glassBlur: Int = 0,
    val backgroundBlur: Int = 0,
    val soundVolume: Float = -1f,
    val vibrationDurationMs: Int = -1,
)

data class EffectiveEffectSettings(
    val profile: PowerProfile,
    val backgroundEnabled: Boolean,
    val backgroundType: String,
    val keyEffectsEnabled: Boolean,
    val keyAnimationStyle: String,
    val particlesEnabled: Boolean,
    val keyRgbEnabled: Boolean,
    val keyRgbSpeed: Int,
    val keyRgbStatic: Boolean,
    val glassModeEnabled: Boolean,
    val glassBlur: Int,
    val backgroundBlur: Int,
    val simplifiedSuggestions: Boolean,
    val soundVolume: Float,
    val vibrationDurationMs: Int,
    val aiRequiresConfirmation: Boolean,
)

/**
 * Pure resolution layer for Battery / Game modes.
 *
 * Overrides are computed dynamically from [BaseEffectSettings] without mutating stored user
 * preferences, so switching back to [PowerProfile.NORMAL] immediately restores original values.
 */
object PowerModeResolver {
    const val LOW_BATTERY_THRESHOLD_PERCENT = 20
    const val GAME_MAX_SOUND_VOLUME = 0.25f
    const val GAME_MAX_VIBRATION_MS = 10

    fun parsePackageList(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(',', ';', '\n', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun resolveProfile(inputs: PowerModeInputs): PowerProfile {
        val gameTriggered = inputs.manualGameMode || (
            inputs.autoGamePackagesEnabled
                && !inputs.activePackage.isNullOrBlank()
                && inputs.activePackage in inputs.gamePackages
            )
        if (gameTriggered) return PowerProfile.GAME

        val batteryTriggered = inputs.manualBatteryMode || (
            inputs.autoLowBatteryEnabled
                && inputs.batteryPercent in 0 until LOW_BATTERY_THRESHOLD_PERCENT
            )
        if (batteryTriggered) return PowerProfile.BATTERY

        return PowerProfile.NORMAL
    }

    fun applyOverrides(
        base: BaseEffectSettings,
        profile: PowerProfile,
    ): EffectiveEffectSettings {
        return when (profile) {
            PowerProfile.NORMAL -> EffectiveEffectSettings(
                profile = PowerProfile.NORMAL,
                backgroundEnabled = base.backgroundEnabled,
                backgroundType = base.backgroundType,
                keyEffectsEnabled = base.keyEffectsEnabled,
                keyAnimationStyle = base.keyAnimationStyle,
                particlesEnabled = base.backgroundEnabled && (
                    base.backgroundType == "particles" || base.backgroundType == "stars"
                    ),
                keyRgbEnabled = base.keyRgbEnabled,
                keyRgbSpeed = base.keyRgbSpeed,
                keyRgbStatic = false,
                glassModeEnabled = base.glassModeEnabled,
                glassBlur = base.glassBlur,
                backgroundBlur = base.backgroundBlur,
                simplifiedSuggestions = false,
                soundVolume = base.soundVolume,
                vibrationDurationMs = base.vibrationDurationMs,
                aiRequiresConfirmation = false,
            )

            PowerProfile.BATTERY -> EffectiveEffectSettings(
                profile = PowerProfile.BATTERY,
                backgroundEnabled = false,
                backgroundType = "none",
                keyEffectsEnabled = false,
                keyAnimationStyle = "none",
                particlesEnabled = false,
                keyRgbEnabled = base.keyRgbEnabled,
                keyRgbSpeed = 0,
                keyRgbStatic = base.keyRgbEnabled,
                glassModeEnabled = false,
                glassBlur = 0,
                backgroundBlur = 0,
                simplifiedSuggestions = false,
                soundVolume = base.soundVolume,
                vibrationDurationMs = base.vibrationDurationMs,
                aiRequiresConfirmation = true,
            )

            PowerProfile.GAME -> EffectiveEffectSettings(
                profile = PowerProfile.GAME,
                backgroundEnabled = false,
                backgroundType = "none",
                keyEffectsEnabled = false,
                keyAnimationStyle = "none",
                particlesEnabled = false,
                keyRgbEnabled = base.keyRgbEnabled,
                keyRgbSpeed = 0,
                keyRgbStatic = base.keyRgbEnabled,
                glassModeEnabled = false,
                glassBlur = 0,
                backgroundBlur = 0,
                simplifiedSuggestions = true,
                soundVolume = if (base.soundVolume < 0f) {
                    GAME_MAX_SOUND_VOLUME
                } else {
                    base.soundVolume.coerceAtMost(GAME_MAX_SOUND_VOLUME)
                },
                vibrationDurationMs = if (base.vibrationDurationMs < 0) {
                    GAME_MAX_VIBRATION_MS
                } else {
                    base.vibrationDurationMs.coerceAtMost(GAME_MAX_VIBRATION_MS)
                },
                aiRequiresConfirmation = true,
            )
        }
    }
}

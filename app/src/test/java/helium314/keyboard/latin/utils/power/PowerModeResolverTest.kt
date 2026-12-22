// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils.power

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PowerModeResolverTest {
    private val base = BaseEffectSettings(
        backgroundEnabled = true,
        backgroundType = "particles",
        keyEffectsEnabled = true,
        keyAnimationStyle = "ripple",
        keyRgbEnabled = true,
        keyRgbSpeed = 75,
        glassModeEnabled = true,
        glassBlur = 24,
        backgroundBlur = 35,
        soundVolume = 0.8f,
        vibrationDurationMs = 40,
    )

    @Test
    fun resolveProfile_respectsManualAutoAndPrecedence() {
        assertEquals(PowerProfile.NORMAL, PowerModeResolver.resolveProfile(PowerModeInputs()))

        assertEquals(
            PowerProfile.BATTERY,
            PowerModeResolver.resolveProfile(PowerModeInputs(manualBatteryMode = true)),
        )
        assertEquals(
            PowerProfile.BATTERY,
            PowerModeResolver.resolveProfile(
                PowerModeInputs(autoLowBatteryEnabled = true, batteryPercent = 19)
            ),
        )
        assertEquals(
            PowerProfile.NORMAL,
            PowerModeResolver.resolveProfile(
                PowerModeInputs(autoLowBatteryEnabled = true, batteryPercent = 20)
            ),
        )

        val pkgs = PowerModeResolver.parsePackageList("com.game.one, com.game.two\ncom.game.three")
        assertEquals(setOf("com.game.one", "com.game.two", "com.game.three"), pkgs)
        assertEquals(
            PowerProfile.GAME,
            PowerModeResolver.resolveProfile(
                PowerModeInputs(
                    manualBatteryMode = true,
                    autoGamePackagesEnabled = true,
                    activePackage = "com.game.two",
                    gamePackages = pkgs,
                )
            ),
        )
    }

    @Test
    fun applyOverrides_batteryDisablesEffectsKeepsStaticRgbAndRequiresAiConfirmation() {
        val eff = PowerModeResolver.applyOverrides(base, PowerProfile.BATTERY)
        assertEquals(PowerProfile.BATTERY, eff.profile)
        assertFalse(eff.backgroundEnabled)
        assertFalse(eff.keyEffectsEnabled)
        assertFalse(eff.particlesEnabled)
        assertFalse(eff.glassModeEnabled)
        assertEquals(0, eff.glassBlur)
        assertEquals(0, eff.backgroundBlur)
        assertTrue(eff.keyRgbEnabled)
        assertTrue(eff.keyRgbStatic)
        assertEquals(0, eff.keyRgbSpeed)
        assertTrue(eff.aiRequiresConfirmation)
        assertFalse(eff.simplifiedSuggestions)
    }

    @Test
    fun applyOverrides_gameAddsSimplifiedSuggestionsQuietSoundAndMinHaptics() {
        val eff = PowerModeResolver.applyOverrides(base, PowerProfile.GAME)
        assertEquals(PowerProfile.GAME, eff.profile)
        assertFalse(eff.backgroundEnabled)
        assertFalse(eff.particlesEnabled)
        assertFalse(eff.glassModeEnabled)
        assertTrue(eff.keyRgbStatic)
        assertTrue(eff.simplifiedSuggestions)
        assertTrue(eff.aiRequiresConfirmation)
        assertEquals(PowerModeResolver.GAME_MAX_SOUND_VOLUME, eff.soundVolume, 0.001f)
        assertEquals(PowerModeResolver.GAME_MAX_VIBRATION_MS, eff.vibrationDurationMs)

        // Already quieter/zero values stay lower.
        val quiet = base.copy(soundVolume = 0.1f, vibrationDurationMs = 0)
        val effQuiet = PowerModeResolver.applyOverrides(quiet, PowerProfile.GAME)
        assertEquals(0.1f, effQuiet.soundVolume, 0.001f)
        assertEquals(0, effQuiet.vibrationDurationMs)
    }

    @Test
    fun applyOverrides_returningToNormalRestoresExactBaseValues() {
        // Apply battery and game, then resolve normal again using same base object.
        PowerModeResolver.applyOverrides(base, PowerProfile.BATTERY)
        PowerModeResolver.applyOverrides(base, PowerProfile.GAME)
        val restored = PowerModeResolver.applyOverrides(base, PowerProfile.NORMAL)
        assertEquals(base.backgroundEnabled, restored.backgroundEnabled)
        assertEquals(base.backgroundType, restored.backgroundType)
        assertEquals(base.keyEffectsEnabled, restored.keyEffectsEnabled)
        assertEquals(base.keyAnimationStyle, restored.keyAnimationStyle)
        assertEquals(base.keyRgbEnabled, restored.keyRgbEnabled)
        assertEquals(base.keyRgbSpeed, restored.keyRgbSpeed)
        assertFalse(restored.keyRgbStatic)
        assertEquals(base.glassModeEnabled, restored.glassModeEnabled)
        assertEquals(base.glassBlur, restored.glassBlur)
        assertEquals(base.backgroundBlur, restored.backgroundBlur)
        assertEquals(base.soundVolume, restored.soundVolume, 0.001f)
        assertEquals(base.vibrationDurationMs, restored.vibrationDurationMs)
        assertFalse(restored.simplifiedSuggestions)
        assertFalse(restored.aiRequiresConfirmation)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.power.EffectiveSettingsManager
import helium314.keyboard.latin.utils.power.PowerProfile
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun PerformanceScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")

    val autoGameEnabled = prefs.getBoolean(
        Settings.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
        Defaults.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
    )
    val items = listOfNotNull(
        SettingsWithoutKey.POWER_PROFILE_STATUS,
        Settings.PREF_BATTERY_MODE_ENABLED,
        Settings.PREF_GAME_MODE_ENABLED,
        R.string.performance_category_auto,
        Settings.PREF_POWER_AUTO_LOW_BATTERY,
        Settings.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
        if (autoGameEnabled) Settings.PREF_POWER_GAME_PACKAGES else null,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_performance),
        settings = items,
    )
}

fun createPerformanceSettings(context: Context) = listOf(
    Setting(
        context,
        SettingsWithoutKey.POWER_PROFILE_STATUS,
        R.string.power_active_profile_title,
    ) { setting ->
        val ctx = LocalContext.current
        val profile = EffectiveSettingsManager.resolveProfile(ctx)
        val desc = when (profile) {
            PowerProfile.NORMAL -> stringResource(R.string.power_profile_normal)
            PowerProfile.BATTERY -> stringResource(R.string.power_profile_battery)
            PowerProfile.GAME -> stringResource(R.string.power_profile_game)
        }
        Preference(name = setting.title, description = desc, onClick = { })
    },
    Setting(
        context,
        Settings.PREF_BATTERY_MODE_ENABLED,
        R.string.power_battery_mode_title,
        R.string.power_battery_mode_summary,
    ) {
        val ctx = LocalContext.current
        SwitchPreference(it, Defaults.PREF_BATTERY_MODE_ENABLED) {
            CustomizationManager.refresh(ctx)
        }
    },
    Setting(
        context,
        Settings.PREF_GAME_MODE_ENABLED,
        R.string.power_game_mode_title,
        R.string.power_game_mode_summary,
    ) {
        val ctx = LocalContext.current
        SwitchPreference(it, Defaults.PREF_GAME_MODE_ENABLED) {
            CustomizationManager.refresh(ctx)
        }
    },
    Setting(
        context,
        Settings.PREF_POWER_AUTO_LOW_BATTERY,
        R.string.power_auto_low_battery_title,
        R.string.power_auto_low_battery_summary,
    ) {
        val ctx = LocalContext.current
        SwitchPreference(it, Defaults.PREF_POWER_AUTO_LOW_BATTERY) {
            CustomizationManager.refresh(ctx)
        }
    },
    Setting(
        context,
        Settings.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED,
        R.string.power_auto_game_packages_title,
        R.string.power_auto_game_packages_summary,
    ) {
        val ctx = LocalContext.current
        SwitchPreference(it, Defaults.PREF_POWER_AUTO_GAME_PACKAGES_ENABLED) {
            CustomizationManager.refresh(ctx)
        }
    },
    Setting(
        context,
        Settings.PREF_POWER_GAME_PACKAGES,
        R.string.power_game_packages_title,
        R.string.power_game_packages_summary,
    ) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        val current = prefs.getString(setting.key, Defaults.PREF_POWER_GAME_PACKAGES).orEmpty()
        Preference(
            name = setting.title,
            description = current.ifBlank { setting.description },
            onClick = { showDialog = true },
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                title = { Text(setting.title) },
                textInputLabel = { Text(stringResource(R.string.power_game_packages_hint)) },
                initialText = current,
                onConfirmed = {
                    prefs.edit { putString(setting.key, it.trim()) }
                    CustomizationManager.refresh(ctx)
                },
            )
        }
    },
)

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            PerformanceScreen { }
        }
    }
}

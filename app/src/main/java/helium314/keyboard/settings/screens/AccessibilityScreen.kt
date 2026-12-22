// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.accessibility.AccessibilityUtils
import helium314.keyboard.accessibility.DwellConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun AccessibilityScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")

    val dwellEnabled = prefs.getBoolean(Settings.PREF_DWELL_TO_TYPE_ENABLED, Defaults.PREF_DWELL_TO_TYPE_ENABLED)
    val suspendedBySystem = runCatching {
        AccessibilityUtils.instance.shouldSuspendDwellForSystemAccessibility()
    }.getOrDefault(false)

    val items = listOfNotNull(
        Settings.PREF_DWELL_TO_TYPE_ENABLED,
        if (dwellEnabled && suspendedBySystem) SettingsWithoutKey.DWELL_SYSTEM_ACCESSIBILITY_NOTICE else null,
        if (dwellEnabled) Settings.PREF_DWELL_DURATION_MS else null,
        if (dwellEnabled) Settings.PREF_DWELL_TOLERANCE_PX else null,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_accessibility),
        settings = items,
    )
}

fun createAccessibilitySettings(context: Context) = listOf(
    Setting(
        context,
        Settings.PREF_DWELL_TO_TYPE_ENABLED,
        R.string.dwell_to_type_title,
        R.string.dwell_to_type_summary,
    ) {
        SwitchPreference(it, Defaults.PREF_DWELL_TO_TYPE_ENABLED)
    },
    Setting(
        context,
        SettingsWithoutKey.DWELL_SYSTEM_ACCESSIBILITY_NOTICE,
        R.string.dwell_suspended_by_system_accessibility_title,
        R.string.dwell_suspended_by_system_accessibility_summary,
    ) {
        Preference(
            name = it.title,
            description = it.description,
            onClick = { },
        )
    },
    Setting(
        context,
        Settings.PREF_DWELL_DURATION_MS,
        R.string.dwell_duration_title,
    ) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_DWELL_DURATION_MS,
            range = DwellConfig.MIN_DURATION_MS.toFloat()..DwellConfig.MAX_DURATION_MS.toFloat(),
            description = { stringResource(R.string.abbreviation_unit_milliseconds, it.toString()) },
        )
    },
    Setting(
        context,
        Settings.PREF_DWELL_TOLERANCE_PX,
        R.string.dwell_tolerance_title,
    ) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_DWELL_TOLERANCE_PX,
            range = DwellConfig.MIN_TOLERANCE_PX..DwellConfig.MAX_TOLERANCE_PX,
            description = { stringResource(R.string.abbreviation_unit_pixels, it.toString()) },
        )
    },
)

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AccessibilityScreen { }
        }
    }
}

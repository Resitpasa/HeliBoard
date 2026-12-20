package helium314.keyboard.settings.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.MacroPaletteActivity
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.customization.AnimatedBackgroundType
import helium314.keyboard.latin.utils.customization.CustomizationManager
import helium314.keyboard.latin.utils.customization.GestureAction
import helium314.keyboard.latin.utils.customization.KeyAnimationStyle
import helium314.keyboard.latin.utils.customization.PerAppProfile
import helium314.keyboard.latin.utils.customization.SecureKeyStore
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun CustomizationScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.customization_screen_title),
        settings = emptyList<Any?>(),
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(stringResource(R.string.keyboard_animations_title), style = MaterialTheme.typography.titleMedium)
                Setting(
                    ctx, Settings.PREF_KEYBOARD_ANIMATIONS_ENABLED,
                    R.string.keyboard_animations_title, R.string.keyboard_animations_summary
                ) { SwitchPreference(it, Defaults.PREF_KEYBOARD_ANIMATIONS_ENABLED) }.Preference()
                SimpleChoice("Key press animation", Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.ALL)
                IntPref("Intensity (0-100)", Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, Defaults.PREF_KEY_PRESS_ANIMATION_INTENSITY)
                IntPref("Speed (0-100)", Settings.PREF_KEY_PRESS_ANIMATION_SPEED, Defaults.PREF_KEY_PRESS_ANIMATION_SPEED)

                Spacer(Modifier.height(8.dp))
                Setting(
                    ctx, Settings.PREF_ANIMATED_BACKGROUND_ENABLED,
                    R.string.animated_background_title, R.string.animated_background_summary
                ) { SwitchPreference(it, Defaults.PREF_ANIMATED_BACKGROUND_ENABLED) }.Preference()
                SimpleChoice("Background type", Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.ALL)
                IntPref("Background speed (0-100)", Settings.PREF_ANIMATED_BACKGROUND_SPEED, Defaults.PREF_ANIMATED_BACKGROUND_SPEED)
                IntPref("Background intensity (0-100)", Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, Defaults.PREF_ANIMATED_BACKGROUND_INTENSITY)
                Setting(
                    ctx, Settings.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER,
                    R.string.animated_background_reduce_motion_battery_saver
                ) { SwitchPreference(it, Defaults.PREF_ANIMATED_BACKGROUND_REDUCE_MOTION_BATTERY_SAVER) }.Preference()

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.per_app_profiles_title), style = MaterialTheme.typography.titleMedium)
                Setting(
                    ctx, Settings.PREF_PER_APP_PROFILES_ENABLED,
                    R.string.per_app_profiles_title, R.string.per_app_profiles_summary
                ) { SwitchPreference(it, Defaults.PREF_PER_APP_PROFILES_ENABLED) }.Preference()
                PerAppProfilesEditor()

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.custom_gestures_title), style = MaterialTheme.typography.titleMedium)
                Setting(
                    ctx, Settings.PREF_CUSTOM_GESTURES_ENABLED,
                    R.string.custom_gestures_title, R.string.custom_gestures_summary
                ) { SwitchPreference(it, Defaults.PREF_CUSTOM_GESTURES_ENABLED) }.Preference()
                GestureActionPref(R.string.gesture_border_left, Settings.PREF_GESTURE_ACTION_BORDER_LEFT, Defaults.PREF_GESTURE_ACTION_BORDER_LEFT)
                GestureActionPref(R.string.gesture_border_right, Settings.PREF_GESTURE_ACTION_BORDER_RIGHT, Defaults.PREF_GESTURE_ACTION_BORDER_RIGHT)
                GestureActionPref(R.string.gesture_border_top, Settings.PREF_GESTURE_ACTION_BORDER_TOP, Defaults.PREF_GESTURE_ACTION_BORDER_TOP)
                GestureActionPref(R.string.gesture_border_bottom, Settings.PREF_GESTURE_ACTION_BORDER_BOTTOM, Defaults.PREF_GESTURE_ACTION_BORDER_BOTTOM)

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.customization_macros_title), style = MaterialTheme.typography.titleMedium)
                Button(onClick = { ctx.startActivity(Intent(ctx, MacroPaletteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                    Text(stringResource(R.string.macros_summary))
                }

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.ai_settings_title), style = MaterialTheme.typography.titleMedium)
                Setting(
                    ctx, Settings.PREF_AI_ENABLED,
                    R.string.ai_enabled, R.string.ai_enabled_summary
                ) { SwitchPreference(it, Defaults.PREF_AI_ENABLED) }.Preference()
                AiSettingsEditor()
            }
        }
    )
}

@Composable
private fun SimpleChoice(label: String, key: String, def: String, options: List<String>) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var value by rememberSaveable { mutableStateOf(prefs.getString(key, def) ?: def) }
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Row(modifier = Modifier.fillMaxWidth()) {
        options.take(4).forEach { opt ->
            val selected = value == opt
            val mod = Modifier.padding(end = 4.dp)
            if (selected) Button(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(opt.take(6)) }
            else OutlinedButton(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(opt.take(6)) }
        }
    }
    if (options.size > 4) {
        Row(modifier = Modifier.fillMaxWidth()) {
            options.drop(4).forEach { opt ->
                val selected = value == opt
                val mod = Modifier.padding(end = 4.dp)
                if (selected) Button(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(opt.take(8)) }
                else OutlinedButton(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(opt.take(8)) }
            }
        }
    }
}

@Composable
private fun IntPref(label: String, key: String, def: Int) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var value by rememberSaveable { mutableStateOf(prefs.getInt(key, def).toString()) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it.filter { c -> c.isDigit() }
            value.toIntOrNull()?.coerceIn(0, 100)?.let { v -> prefs.edit { putInt(key, v) } }
        },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
}

@Composable
private fun GestureActionPref(labelRes: Int, key: String, def: String) {
    val ctx = LocalContext.current
    Setting(ctx, key, labelRes) { setting ->
        ListPreference(setting, GestureAction.ALL.map { it to it }, def)
    }.Preference()
}

@Composable
private fun PerAppProfilesEditor() {
    val ctx = LocalContext.current
    var packageName by rememberSaveable { mutableStateOf(CustomizationManager.getActivePackage().orEmpty()) }
    var themeColors by rememberSaveable { mutableStateOf("") }
    var toolbarKeys by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    Text("Active app: ${CustomizationManager.getActivePackage() ?: "(unknown)"}", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(value = packageName, onValueChange = { packageName = it }, label = { Text("Package name (e.g. com.whatsapp)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = themeColors, onValueChange = { themeColors = it }, label = { Text("Theme colors name (optional)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = toolbarKeys, onValueChange = { toolbarKeys = it }, label = { Text("Toolbar keys pref override (optional)") }, modifier = Modifier.fillMaxWidth())
    Row {
        Button(onClick = {
            val pkg = packageName.trim()
            if (pkg.isBlank()) { status = "Package name required"; return@Button }
            val profile = PerAppProfile(
                packageName = pkg,
                enabled = true,
                themeColors = themeColors.trim().ifBlank { null },
                themeColorsNight = themeColors.trim().ifBlank { null },
                toolbarKeysPref = toolbarKeys.trim().ifBlank { null },
                keyAnimationStyle = ctx.prefs().getString(Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE),
                animatedBackgroundType = ctx.prefs().getString(Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE),
            )
            CustomizationManager.upsertProfile(ctx, profile)
            status = "Saved profile for $pkg"
        }) { Text("Save profile") }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = {
            val pkg = packageName.trim()
            if (pkg.isNotBlank()) { CustomizationManager.removeProfile(ctx, pkg); status = "Removed $pkg" }
        }) { Text("Remove") }
    }
    val profiles = CustomizationManager.getProfiles(ctx)
    if (profiles.isNotEmpty()) {
        Text("Saved profiles: " + profiles.joinToString { it.packageName }, style = MaterialTheme.typography.bodySmall)
    }
    if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun AiSettingsEditor() {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var apiUrl by rememberSaveable { mutableStateOf(prefs.getString(Settings.PREF_AI_API_URL, Defaults.PREF_AI_API_URL) ?: Defaults.PREF_AI_API_URL) }
    var model by rememberSaveable { mutableStateOf(prefs.getString(Settings.PREF_AI_MODEL, Defaults.PREF_AI_MODEL) ?: Defaults.PREF_AI_MODEL) }
    var systemPrompt by rememberSaveable { mutableStateOf(prefs.getString(Settings.PREF_AI_SYSTEM_PROMPT, Defaults.PREF_AI_SYSTEM_PROMPT) ?: Defaults.PREF_AI_SYSTEM_PROMPT) }
    var apiKey by rememberSaveable { mutableStateOf(SecureKeyStore.getApiKey(ctx).orEmpty()) }
    var maxTokens by rememberSaveable { mutableStateOf(prefs.getInt(Settings.PREF_AI_MAX_TOKENS, Defaults.PREF_AI_MAX_TOKENS).toString()) }
    var temp by rememberSaveable { mutableStateOf(prefs.getFloat(Settings.PREF_AI_TEMPERATURE, Defaults.PREF_AI_TEMPERATURE).toString()) }
    OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text(stringResource(R.string.ai_api_url)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text(stringResource(R.string.ai_api_key)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text(stringResource(R.string.ai_model)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = systemPrompt, onValueChange = { systemPrompt = it }, label = { Text(stringResource(R.string.ai_system_prompt)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
    Row {
        OutlinedTextField(value = temp, onValueChange = { temp = it }, label = { Text(stringResource(R.string.ai_temperature)) }, modifier = Modifier.weight(1f), singleLine = true)
        Spacer(Modifier.padding(4.dp))
        OutlinedTextField(value = maxTokens, onValueChange = { maxTokens = it }, label = { Text(stringResource(R.string.ai_max_tokens)) }, modifier = Modifier.weight(1f), singleLine = true)
    }
    Row {
        Button(onClick = {
            prefs.edit().putString(Settings.PREF_AI_API_URL, apiUrl.trim()).putString(Settings.PREF_AI_MODEL, model.trim())
                .putString(Settings.PREF_AI_SYSTEM_PROMPT, systemPrompt).putFloat(Settings.PREF_AI_TEMPERATURE, temp.toFloatOrNull() ?: Defaults.PREF_AI_TEMPERATURE)
                .putInt(Settings.PREF_AI_MAX_TOKENS, maxTokens.toIntOrNull() ?: Defaults.PREF_AI_MAX_TOKENS).apply()
            SecureKeyStore.setApiKey(ctx, apiKey.trim())
            Toast.makeText(ctx, "AI settings saved", Toast.LENGTH_SHORT).show()
        }) { Text("Save AI settings") }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = { SecureKeyStore.clearApiKey(ctx); apiKey = ""; Toast.makeText(ctx, "API key cleared", Toast.LENGTH_SHORT).show() }) { Text("Clear key") }
    }
}

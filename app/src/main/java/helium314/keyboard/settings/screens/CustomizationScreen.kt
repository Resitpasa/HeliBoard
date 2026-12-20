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
import helium314.keyboard.latin.ai.AiAssistantClient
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
                SimpleChoice(stringResource(R.string.customization_key_press_animation), Settings.PREF_KEY_PRESS_ANIMATION_STYLE, Defaults.PREF_KEY_PRESS_ANIMATION_STYLE, KeyAnimationStyle.ALL)
                IntPref(stringResource(R.string.customization_intensity), Settings.PREF_KEY_PRESS_ANIMATION_INTENSITY, Defaults.PREF_KEY_PRESS_ANIMATION_INTENSITY)
                IntPref(stringResource(R.string.customization_speed), Settings.PREF_KEY_PRESS_ANIMATION_SPEED, Defaults.PREF_KEY_PRESS_ANIMATION_SPEED)

                Spacer(Modifier.height(8.dp))
                Setting(
                    ctx, Settings.PREF_ANIMATED_BACKGROUND_ENABLED,
                    R.string.animated_background_title, R.string.animated_background_summary
                ) { SwitchPreference(it, Defaults.PREF_ANIMATED_BACKGROUND_ENABLED) }.Preference()
                SimpleChoice(stringResource(R.string.customization_background_type), Settings.PREF_ANIMATED_BACKGROUND_TYPE, Defaults.PREF_ANIMATED_BACKGROUND_TYPE, AnimatedBackgroundType.ALL)
                IntPref(stringResource(R.string.customization_background_speed), Settings.PREF_ANIMATED_BACKGROUND_SPEED, Defaults.PREF_ANIMATED_BACKGROUND_SPEED)
                IntPref(stringResource(R.string.customization_background_intensity), Settings.PREF_ANIMATED_BACKGROUND_INTENSITY, Defaults.PREF_ANIMATED_BACKGROUND_INTENSITY)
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
                    Text(stringResource(R.string.customization_open_macros))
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
    @Composable
    fun optionLabel(opt: String): String = when (opt) {
        KeyAnimationStyle.NONE, AnimatedBackgroundType.NONE, GestureAction.NONE -> "Kapalı"
        KeyAnimationStyle.RIPPLE -> "Dalga"
        KeyAnimationStyle.NEON_GLOW -> "Neon"
        KeyAnimationStyle.SCALE_BOUNCE -> "Zıplama"
        KeyAnimationStyle.FADE_WAVE -> "Solma"
        KeyAnimationStyle.WAVE -> "Dalgacık"
        AnimatedBackgroundType.GRADIENT -> "Gradyan"
        AnimatedBackgroundType.PARTICLES -> "Parçacık"
        AnimatedBackgroundType.IMAGE_LOOP -> "Döngü"
        else -> opt
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        options.take(4).forEach { opt ->
            val selected = value == opt
            val mod = Modifier.padding(end = 4.dp)
            if (selected) Button(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(optionLabel(opt)) }
            else OutlinedButton(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(optionLabel(opt)) }
        }
    }
    if (options.size > 4) {
        Row(modifier = Modifier.fillMaxWidth()) {
            options.drop(4).forEach { opt ->
                val selected = value == opt
                val mod = Modifier.padding(end = 4.dp)
                if (selected) Button(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(optionLabel(opt)) }
                else OutlinedButton(onClick = { value = opt; prefs.edit { putString(key, opt) } }, modifier = mod) { Text(optionLabel(opt)) }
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
        ListPreference(setting, GestureAction.ALL.map { actionLabel(ctx, it) to it }, def)
    }.Preference()
}

private fun actionLabel(ctx: android.content.Context, action: String): String = when (action) {
    GestureAction.NONE -> "Yok"
    GestureAction.CURSOR_LEFT -> "İmleç sola"
    GestureAction.CURSOR_RIGHT -> "İmleç sağa"
    GestureAction.CURSOR_UP -> "İmleç yukarı"
    GestureAction.CURSOR_DOWN -> "İmleç aşağı"
    GestureAction.SELECT_ALL -> "Tümünü seç"
    GestureAction.UNDO -> "Geri al"
    GestureAction.REDO -> "Yinele"
    GestureAction.OPEN_CLIPBOARD -> "Panoyu aç"
    GestureAction.OPEN_AI -> "YZ'yi aç"
    GestureAction.DELETE_WORD -> "Kelime sil"
    GestureAction.HOME -> "Satır başı"
    GestureAction.END -> "Satır sonu"
    else -> action
}

@Composable
private fun PerAppProfilesEditor() {
    val ctx = LocalContext.current
    var packageName by rememberSaveable { mutableStateOf(CustomizationManager.getActivePackage().orEmpty()) }
    var themeColors by rememberSaveable { mutableStateOf("") }
    var toolbarKeys by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val active = CustomizationManager.getActivePackage() ?: stringResource(R.string.customization_active_app_unknown)
    Text(stringResource(R.string.customization_active_app, active), style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(value = packageName, onValueChange = { packageName = it }, label = { Text(stringResource(R.string.customization_package_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = themeColors, onValueChange = { themeColors = it }, label = { Text(stringResource(R.string.customization_theme_colors_optional)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(value = toolbarKeys, onValueChange = { toolbarKeys = it }, label = { Text(stringResource(R.string.customization_toolbar_keys_optional)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    Row {
        Button(onClick = {
            val pkg = packageName.trim()
            if (pkg.isBlank()) { status = ctx.getString(R.string.customization_package_required); return@Button }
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
            status = ctx.getString(R.string.customization_profile_saved, pkg)
        }) { Text(stringResource(R.string.customization_save_profile)) }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = {
            val pkg = packageName.trim()
            if (pkg.isNotBlank()) { CustomizationManager.removeProfile(ctx, pkg); status = ctx.getString(R.string.customization_profile_removed, pkg) }
        }) { Text(stringResource(R.string.customization_remove_profile)) }
    }
    val profiles = CustomizationManager.getProfiles(ctx)
    if (profiles.isNotEmpty()) {
        Text(stringResource(R.string.customization_saved_profiles, profiles.joinToString { it.packageName }), style = MaterialTheme.typography.bodySmall)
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
            if (!AiAssistantClient.isHttpsUrl(apiUrl)) {
                Toast.makeText(ctx, ctx.getString(R.string.customization_https_required), Toast.LENGTH_SHORT).show()
                return@Button
            }
            prefs.edit().putString(Settings.PREF_AI_API_URL, apiUrl.trim()).putString(Settings.PREF_AI_MODEL, model.trim())
                .putString(Settings.PREF_AI_SYSTEM_PROMPT, systemPrompt).putFloat(Settings.PREF_AI_TEMPERATURE, temp.toFloatOrNull() ?: Defaults.PREF_AI_TEMPERATURE)
                .putInt(Settings.PREF_AI_MAX_TOKENS, maxTokens.toIntOrNull() ?: Defaults.PREF_AI_MAX_TOKENS).apply()
            SecureKeyStore.setApiKey(ctx, apiKey.trim())
            Toast.makeText(ctx, ctx.getString(R.string.customization_ai_saved), Toast.LENGTH_SHORT).show()
        }) { Text(stringResource(R.string.customization_save_ai_settings)) }
        Spacer(Modifier.padding(4.dp))
        OutlinedButton(onClick = { SecureKeyStore.clearApiKey(ctx); apiKey = ""; Toast.makeText(ctx, ctx.getString(R.string.customization_ai_key_cleared), Toast.LENGTH_SHORT).show() }) { Text(stringResource(R.string.customization_clear_key)) }
    }
}

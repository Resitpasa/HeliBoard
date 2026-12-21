# AGENTS.md - HeliBoard custom work log

This file is the persistent memory for OpenCode/agent work on this fork.
Update this file whenever architectural decisions are made, files are added/changed, or next steps change.

## Project summary
- Repo: HeliBoard (AOSP/OpenBoard-based Android keyboard)
- Root: `/data/data/com.termux/files/home/HeliBoard`
- Package: `helium314.keyboard.latin`
- Build: Gradle Kotlin DSL (`app/build.gradle.kts`), minSdk 21, targetSdk/compileSdk 37, Java/Kotlin 17
- Main IME service: `app/src/main/java/helium314/keyboard/latin/LatinIME.java`
- Settings UI: Jetpack Compose under `app/src/main/java/helium314/keyboard/settings/`
- Keyboard view/rendering: `app/src/main/java/helium314/keyboard/keyboard/`

## User-requested scope (2026-12-20)
Implement autonomously (no permission prompts), fix issues until working, and keep this memory updated.

1. Advanced customizations / animated keyboard engine:
   - User-created animated keyboard themes.
   - Animated gradient / particle / glow / looped visual/GIF-like background support (performance/battery friendly, toggle + speed/intensity).
   - Advanced key press animations (ripple, neon glow, scale bounce, fade wave, wave etc.) with speed/intensity controls.
   - Per-app profiles: auto-apply theme/animation/toolbar layout/shortcut set based on foreground app package.
   - Smart Action Bar and macro/shortcut keys (text templates, date/time vars, multi-step quick actions), customizable buttons.
   - Custom edge/swipe gestures: assign actions (cursor move, selection, undo/redo, clipboard, open AI menu, etc.) to swipe directions.

2. Advanced AI assistant system:
   - OpenAI-compatible custom API support (API URL, API key, model name), store API key securely.
   - Quick AI panel from toolbar/shortcut: process selected text (or last sentence/paragraph) with proofread/summarize/tone/translate/custom prompt templates.
   - Preview before applying (Apply / Regenerate / Copy / Cancel).
   - Graceful error/status messages on network/API failures (no crashes).

3. GitHub Actions APK build workflow:
   - `.github/workflows/build-apk.yml` builds debug APK on push and workflow_dispatch and uploads artifact.

## Working rules for future agents
- Do not ask the user for confirmation; implement directly.
- If build/syntax/conflict errors occur, debug and fix automatically.
- Keep changes consistent with existing code style/architecture.
- Record every major change and next step here.

## Analysis notes (initial)
- `LatinIME.java` is large and central; hook points for AI panel / per-app profile switching / gestures must be minimally invasive.
- `Settings`/prefs are stored via `Settings` + shared prefs (`latin.App.prefs()` / `Settings.getValues()` patterns used across codebase).
- Toolbar is customizable (`ToolbarSettings`, `ToolbarKeyStrings`, `keyboard.internal.keyboard_parser.floris.ToolbarKeyStrings.kt` / related). Need to locate actual implementation.
- Theme/colors handled by `colors/` and keyboard view classes (`KeyboardView`, `MainKeyboardView`, `KeyboardActionListener` etc.).
- No existing GitHub workflow `build-apk.yml` found (only issue templates in `.github/`).

## TODO / progress tracker
- [x] Create AGENTS.md
- [ ] Analyze key classes (LatinIME, KeyboardView/MainKeyboardView, toolbar, Settings/prefs, colors)
- [ ] Design & add settings/storage for animations, profiles, gestures, AI
- [ ] Implement animation engine (background + key effects)
- [ ] Implement per-app profiles
- [ ] Implement Action Bar macros/custom actions
- [ ] Implement custom gestures
- [ ] Implement AI client + secure key storage + UI panel
- [ ] Add workflow `.github/workflows/build-apk.yml`
- [ ] Build/test and fix errors
- [ ] Final AGENTS.md update


## Progress update (autonomous implementation pass 1)
- Created `.github/workflows/build-apk.yml` (push + workflow_dispatch, debug APK artifact).
- Added customization foundation:
  - `app/src/main/java/helium314/keyboard/latin/utils/customization/CustomizationModels.kt` (per-app profile, macro models, enums).
  - `app/src/main/java/helium314/keyboard/latin/utils/customization/SecureKeyStore.kt` (AndroidKeyStore AES/GCM secret storage for AI API key).
  - `app/src/main/java/helium314/keyboard/latin/utils/customization/CustomizationManager.kt` (profile/macro persistence, active package tracking, effective pref overrides, battery-saver animation gating).
  - `app/src/main/java/helium314/keyboard/latin/utils/customization/LatinImeBridge.kt` (bridge for AI panel to read selected/context text and apply/copy result).
- Added AI/macros:
  - `app/src/main/java/helium314/keyboard/latin/ai/AiAssistantClient.kt` (OpenAI-compatible chat completions client, graceful errors).
  - `app/src/main/java/helium314/keyboard/latin/ai/AiAssistantActivity.kt` (quick AI panel: proofread/summarize/tone/translate/custom, preview/apply/regenerate/copy/cancel).
  - `app/src/main/java/helium314/keyboard/latin/ai/MacroPaletteActivity.kt` (macro list/add/delete/run with {date}/{time}/{datetime}/{clipboard} templates).
- Toolbar/action integration:
  - Added `KeyCode.AI_ASSISTANT` / `KeyCode.MACRO_PALETTE`.
  - Added `ToolbarKey.AI` / `ToolbarKey.MACRO` and mappings in `ToolbarUtils.kt`.
  - Added icons `ic_ai.xml`, `ic_macro.xml` and `KeyboardIconsSet.kt` mappings.
  - `KeyboardActionListenerImpl.kt` launches AI/Macro activities for toolbar key codes.
  - `ToolbarUtils.kt` now reads effective toolbar prefs via `CustomizationManager` (per-app toolbar override hook).
- Settings/prefs plumbing:
  - Added defaults in `Defaults.kt` and pref keys in `Settings.java` for animations/background/profiles/gestures/AI/macros.
  - Added `SettingsValues` fields for new features.
  - Added `INTERNET` permission and registered AI/Macro activities in manifest.
  - `App.kt` initializes `CustomizationManager`; `LatinIME` tracks active package and attaches bridge.
- Strings/resources updated (`strings.xml`) for new features/toolbar keys.

## Remaining work (must complete)
- Add customization settings UI screens (animations, per-app profiles, gestures, AI config incl. secure API key input, macro manager) and wire into nav/main/settings container.
- Implement actual animated background rendering + key press animation effects in keyboard views.
- Implement per-app profile runtime application (theme/animation/toolbar/shortcut set) on app package change.
- Implement custom edge/swipe gesture detection and action dispatch.
- Ensure AI panel uses selected text or last sentence/paragraph robustly and never crashes on API/network errors.
- Build/test (`./gradlew :app:assembleDebug` or at least compile checks available in environment) and fix issues.
- Update this AGENTS.md with final architecture/decisions and verification status.

## Progress update (autonomous implementation pass 2)
- Added settings UI + wiring:
  - `app/src/main/java/helium314/keyboard/settings/screens/CustomizationScreen.kt` (animations/background controls, per-app profile editor, edge gesture action mapping, macro palette launcher, AI config with secure API key save/clear).
  - Wired route/screen into `app/src/main/java/helium314/keyboard/settings/SettingsNavHost.kt` (`Customization` destination) and menu entry in `app/src/main/java/helium314/keyboard/settings/screens/MainSettingsScreen.kt`.
- Animation engine/runtime hooks:
  - `app/src/main/java/helium314/keyboard/keyboard/KeyboardView.java` now starts/stops `KeyboardAnimationController` on attach/visibility/detach (background/effects already drawn in onDraw path).
  - `app/src/main/java/helium314/keyboard/keyboard/MainKeyboardView.java` triggers key press animation hook (existing) and now handles custom edge gestures.
- Per-app profiles:
  - `app/src/main/java/helium314/keyboard/keyboard/KeyboardTheme.kt` applies active profile theme color overrides (`themeColors` / `themeColorsNight`).
  - Existing `CustomizationManager` effective-pref helpers used for toolbar/animation/background values; LatinIME already tracks active package and attaches bridge.
- Custom gestures:
  - Implemented edge-swipe gesture detection/dispatch in `MainKeyboardView.java` (left/right/top/bottom actions configurable; supports cursor move/select/undo/redo/clipboard/AI/delete word/home/end).
- AI/macros:
  - Fixed `SecureKeyStore.kt` API (`setApiKey/getApiKey/clearApiKey`) used by settings screen; secure storage remains AndroidKeyStore AES/GCM based.
  - Verified AI panel/client/macro activities present; AI client returns graceful errors for config/network/API failures.
- Resources:
  - Added missing customization settings strings in `app/src/main/res/values/strings.xml`.
- Workflow:
  - Verified `.github/workflows/build-apk.yml` exists (push + workflow_dispatch, debug APK artifact upload).

## Verification status
- Fixed `:app:compileDebugKotlin` errors in `CustomizationScreen.kt`: every `Setting(...)` now supplies the mandatory `content` composable lambda; invalid `content = {}` on `ListPreference` removed; rendered via `Setting.Preference()` inside the custom `SearchSettingsScreen` content column.
- Installed JDK 17 + Android SDK 37 locally and ran `./gradlew :app:compileDebugKotlin -Pandroid.aapt2FromMavenOverride=.../usr/bin/aapt2` successfully (Termux aarch64 requires the local AAPT2 override; AGP's bundled linux AAPT2 is not runnable here). Only pre-existing deprecation warnings remain.
- Performed static inspection and fixed obvious issues found during earlier passes (SecureKeyStore method mismatch, duplicate import in `MainKeyboardView`, `KeyboardView` lifecycle hook formatting).
- Changes committed locally; push was skipped at user's direction because no GitHub credentials are configured in this environment.

## Remaining risks / follow-ups
- Run `./gradlew :app:assembleDebug` in a standard Java/Android SDK environment (CI workflow should cover this) and fix any compile issues.
- Per-app profile switching currently applies via effective settings/theme lookup; may need explicit keyboard/theme reload trigger on package change for immediate visual update in all cases.
- Animated "image/GIF loop" background currently uses safe gradient fallback in controller; full GIF decoding/playback can be added later if desired.
- Macro UI supports text templates; advanced multi-step macro editor/actions can be expanded.

## Progress update (native JNI libraries fix)
- Crash fix for missing `libjni_latinime.so` / `libjni_latinimegoogle.so`:
  - OpenBoard repo (`erkserkserks/openboard`) ships only prebuilt `libjni_latinimegoogle.so` in `app/src/main/jniLibs/<abi>/`; `libjni_latinime.so` is compiled from `app/src/main/jni` via ndkBuild.
  - Downloaded `libjni_latinimegoogle.so` for all 4 ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) from OpenBoard raw GitHub.
  - Extracted matching `libjni_latinime.so` for all 4 ABIs from official HeliBoard v4.2 release APK (native sources unchanged in this fork; NDK prebuilt toolchain is x86_64 and cannot run on this aarch64 host).
  - Placed both libraries in `app/src/main/jniLibs/<abi>/` (default Gradle jniLibs source dir, packaged automatically with existing `abiFilters` and `useLegacyPackaging = true`).
  - Verified with `./gradlew :app:assembleDebug` (using local aapt2 override) — BUILD SUCCESSFUL; APK now contains all 4 ABIs' `libjni_latinime.so` and `libjni_latinimegoogle.so`. Note: Gradle's llvm-strip fails on this host so libs are packaged unstripped (harmless warning).

## Progress update (OpenBoard re-brand, preset themes, Telegram complaints)
- Rebranded app name to OpenBoard: added `app_name` in `values/strings.xml` and `values-tr/strings.xml`, updated `english_ime_name` and manifest labels to `@string/app_name`.
- Replaced launcher icons for all mipmap densities (`ic_launcher.png`, `ic_launcher_round.png`) from `bocchi_icon.jpg`; adaptive icon layers now use `drawable-nodpi/ic_launcher_background.png` and `ic_launcher_foreground.png`.
- Added visible entries in `MainSettingsScreen` + nav routes/screens:
  - `PresetThemesScreen` (fetches `https://raw.githubusercontent.com/Resitpasa/HeliBoard/main/themes/index.json`, one-tap download/apply image as keyboard background, saves colors as user theme in prefs and via `CustomizationManager.saveAppliedPresetTheme`).
  - `ComplaintScreen` + `ComplaintConfig.kt` (Telegram Bot API sendMessage over HTTPS in coroutines, auto getUpdates chat id fallback; CHAT_ID filled from getUpdates).
- Added `themes/index.json` with 3 sample themes and sample images under `themes/images/`.
- Verified `./gradlew :app:assembleDebug --stacktrace -Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` succeeds.

## Progress update (dragon icon, 18 previewed themes, advanced customization settings)
- Launcher icons: regenerated all mipmap densities (`mdpi` 48, `hdpi` 72, `xhdpi` 96, `xxhdpi` 144, `xxxhdpi` 192) for both `ic_launcher.png` and circular `ic_launcher_round.png` from root `dragon_icon.jpg` (centered square crop). Regenerated adaptive `drawable-nodpi/ic_launcher_background.png` (blurred/darkened) and `ic_launcher_foreground.png` (centered rounded-safe dragon) for existing `mipmap-anydpi-v26` adaptive XMLs. Removed old `bocchi_icon.jpg` and `themes/images/bocchi.jpg`.
- Themes: expanded `themes/index.json` to 18 Turkish themes (name, description, palette, `imageUrl`, `previewUrl`). Generated matching background images in `themes/images/` and keyboard-mockup previews in `themes/previews/` via Pillow. `PresetTheme` now parses `previewUrl`; `PresetThemesScreen` loads preview bitmaps with coroutines/HttpURLConnection and shows a palette gradient placeholder while loading/on failure. "Tek Tıkla İndir ve Uygula" preserved.
- Advanced customization UI/prefs: added settings keys + safe defaults in `Settings.java` / `Defaults.kt`, cached invalidation in `CustomizationManager`, and organized Turkish sections in `CustomizationScreen.kt`: animated background types (gradient flow, particles, stars, GIF, loop), auto palette toggle, key shapes (square/rounded/capsule/hexagon), per-key RGB/rainbow mode + speed, touch effects including particle burst and 3D depth, glassmorphism (blur/transparency), key preview popup show/size/style, mechanical sound packs + volume + vibration patterns, font family/weight, total height/key gap/row gap, custom one-handed mode (side/tilt/scale), quick shortcut strip (enabled/items/height), keyboard transparency + background dim/blur, enter key style + suggestion bar visibility/height.
- Runtime hooks: `KeyboardAnimationController` supports stars background, GIF via `Movie` with safe gradient fallback, background dim overlay, RGB rainbow overlay, and `PARTICLE_BURST` / `DEPTH_3D` key effects. All new settings default to safe/opt-in values.
- Verification: `./gradlew :app:assembleDebug --stacktrace -Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` -> BUILD SUCCESSFUL. Verified mipmap dimensions, adaptive icon sizes, and 18 theme index entries + image/preview files exist.

## Progress update (30 new themes + user theme creation/import)
- `themes/index.json` expanded from 18 to 48 Turkish themes; 30 new themes each have background image in `themes/images/<id>.jpg` and preview in `themes/previews/<id>.jpg` (previewUrl `.jpg`).
- `PresetThemes.kt` additions: local custom theme storage (`custom_user_themes` pref), image copy to app-private `custom_theme_images/`, Bitmap palette extraction (dominant/average + accent), hex palette builder, local/remote/gradient background support in `applyTheme`, JSON export/import (`importThemeFromInput` accepts HTTPS URL or raw JSON), shareable JSON stripping local paths.
- `TelegramComplaintSender.sendTheme` sends theme JSON to Telegram chat via existing bot config with Turkish error messages.
- `PresetThemesScreen.kt`: "Özel Temalarım" section at top with preview, apply, copy/share JSON, community send, delete; "Kendi Temanı Oluştur / Yükle" AlertDialog with gallery picker (`GetContent`), auto palette extraction, hex fields, save+apply; URL/JSON import card.
- Added Turkish string resources in `values/strings.xml` and `values-tr/strings.xml`.
- Verified `./gradlew :app:assembleDebug --stacktrace -Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` -> BUILD SUCCESSFUL.

## Progress update (settings reorganization + AI theme/config agent)
- `MainSettingsScreen.kt`: standard HeliBoard rows kept in order; custom rows (Customization, Preset Themes, Complaint) moved to a bottom `PreferenceCategory("Özel Özellikler")` section with descriptions.
- `CustomizationScreen.kt`: replaced flat long list with 6 collapsible cards (default only "Görünüm ve Temalar" expanded): Görünüm ve Temalar, Tuşlar ve Düzen, Animasyon ve Efektler, Ses ve Titreşim, Hareketler/Makrolar/Profiller, Yapay Zeka. All existing controls preserved; added shortcut to PresetThemes and Toolbar settings.
- New prefs/keys/defaults: `PREF_KEY_CORNER_RADIUS`, `PREF_KEY_BORDER_WIDTH`, `PREF_KEY_TRANSPARENCY`, `PREF_ANIMATION_CURVE`, `PREF_REDUCE_MOTION`, `PREF_VIBRATION_ENABLED`.
- New `AiConfigAgent.kt`: `generateAndApplyTheme` asks configured OpenAI-compatible model for strict theme JSON, parses/saves/applies custom theme; `applyNaturalLanguage` applies Turkish natural-language settings changes offline (animations, background type, key effects/shape, RGB/glass, font, sound/vibration packs, one-handed, suggestion/enter, numeric adjustments, color themes).
- `CustomizationScreen` AI section includes API settings, "Yapay Zeka ile Özelleştir" natural-language box, and "AI ile Otomatik Tema Oluştur" box; Appearance section also has AI theme creator and Preset Themes shortcut.
- Verified `./gradlew :app:assembleDebug --stacktrace -Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` -> BUILD SUCCESSFUL.

## Progress update (theme gallery, stats/ratings, reviews, trend badges)
- `PresetThemes.kt`: added `PresetTheme.community` + optional remote stats (`downloads`, `rating`, `ratingCount`), `ThemeStats`, `ThemeReview`; local persistence in `theme_stats_json` / `theme_reviews_json`; `recordDownload` called from `applyTheme`; `submitReview` (replaces user's previous rating), `loadPrivateCustomThemes` / `loadCommunityThemes`, `markThemeCommunity`, `mergedStats`.
- `PresetThemesScreen.kt`: new "Topluluk Temaları" section and "Topluluğa Tema Yükle" button; create dialog has "Topluluk galerisinde paylaş" switch; sharing marks theme community and sends JSON via Telegram. Every theme card shows download count and average rating, expandable 1-5 star + comment form, review list with dates. Automatic badges "Haftanın Teması" (most downloaded / highest rated fallback) and "Trend" (highest rated); badged themes sorted to the top of their sections.
- All new UI text is Turkish.
- Verified `./gradlew :app:assembleDebug --stacktrace -Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` -> BUILD SUCCESSFUL.

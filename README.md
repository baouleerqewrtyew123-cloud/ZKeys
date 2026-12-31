<div align="center">

**English** · [Русский](README.ru.md)

</div>

<div align="center">
  <img src="assets/hero-en.svg" width="100%" alt="ZKeys — an Android keyboard (IME) written in Kotlin, drawn in code">
</div>

<p align="center">
  <a href="https://github.com/zzchhczz/ZKeys/releases/latest"><img src="https://img.shields.io/badge/DOWNLOAD-APK%201.2-171013?style=for-the-badge&logo=android&logoColor=ff4d6d" alt="Download APK 1.2"></a>
  <a href="https://github.com/zzchhczz/ZKeys/actions/workflows/build.yml"><img src="https://github.com/zzchhczz/ZKeys/actions/workflows/build.yml/badge.svg" alt="Build APK"></a>
  <br>
  <img src="https://img.shields.io/badge/KOTLIN-171013?style=for-the-badge&logo=kotlin&logoColor=f5e6e9" alt="Kotlin">
  <img src="https://img.shields.io/badge/COMPOSE-171013?style=for-the-badge&logo=jetpackcompose&logoColor=f5e6e9" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/ANDROID-8.0%20%E2%86%92%2016-171013?style=for-the-badge&logo=android&logoColor=f5e6e9" alt="Android 8.0 → 16">
  <img src="https://img.shields.io/badge/VERSION-1.2-171013?style=for-the-badge&logo=git&logoColor=f5e6e9" alt="Version 1.2">
  <img src="https://img.shields.io/badge/LICENSE-GPL--3.0--or--later-171013?style=for-the-badge&logo=opensourceinitiative&logoColor=f5e6e9" alt="License GPL-3.0-or-later">
</p>

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

**ZKeys** is an open-source keyboard (IME) for Android written in Kotlin. The whole key and panel UI is drawn in code on `Canvas` (no XML layouts); the suggestion strip is built with Jetpack Compose (`ComposeStripView` + `SuggestionStrip`). No ads, no forced data leaving the device.

- Minimum version: Android 8.0 (API 26)
- Target: Android 16 (API 36)
- Package: `com.zkeys.keyboard`
- License: **GPL-3.0-or-later**

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 📥 Download and install

### Ready APK (release)
Download `ZKeys-1.2.apk` from the [**Releases**](https://github.com/zzchhczz/ZKeys/releases/latest) page, allow installation from unknown sources and install it.

### Fresh build from GitHub Actions
1. Open the [**Actions**](https://github.com/zzchhczz/ZKeys/actions) tab → the latest successful **Build & Release APK** run.
2. Download the **`ZKeys-apk`** artifact and unzip it — `app-release.apk` is inside.
3. Install the APK.
4. Enable the keyboard: **Settings → System → Languages & input → On-screen keyboard → Manage on-screen keyboards → ZKeys**, then select it as the current one.

> Release APKs are signed with the debug key so you can install them right away without setting up signing. Publishing to app stores requires your own release key.
> The APK ships 4 ABIs (arm64-v8a, armeabi-v7a, x86, x86_64), so it weighs ~53 MB — most of that is the local LLM library (MediaPipe).

### Build from source
Requirements: JDK 17 and the Android SDK with `platforms;android-36` and `build-tools;36.0.0` (the Gradle wrapper downloads Gradle 8.14.3 itself on the first build — internet needed).

**Fastest — the ready-made script** (finds JDK and the Android SDK, creates `local.properties` if needed, builds the APK and puts it into `dist/`):

```bash
./build.sh          # debug APK in dist/
./build.sh release  # release APK in dist/
```
```bat
build.bat           :: Windows: debug APK in dist\
build.bat release   :: Windows: release APK in dist\
```

Manually: `./gradlew assembleDebug` / `./gradlew assembleRelease` (APK lands in `app/build/outputs/apk/`), or open the project in Android Studio and pick **Build → Build APK(s)**.

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## ✨ Features

### Typing
- **Swipe typing** (two fingers included), configurable trail line; dictionaries in 7 languages (`ru`, `en`, `uk`, `de`, `fr`, `es`, `tr`).
- **Smart typing**:
  - typo protection — weighted distance to neighbouring key centres;
  - dynamic hitbox for the next letter;
  - fast suggestion engine: `Trie` + `SymSpell` + `SQLite` + N-grams (bigrams and trigrams);
  - self-learning from typed words and collocations;
  - Compose suggestion strip with three candidates (the centre one is the most likely);
  - autocorrect and double-space period are **off by default**, enabled in settings; autocorrect never touches personal words and names, and Backspace undoes the replacement.
- **"Erase all"** — hold Backspace and drag onto the bubble that appears; the text is kept and the suggestion strip shows "↩ Bring text back".
- **Language switching** by swiping the spacebar or tapping the edges (`‹ ›`); holding the spacebar starts voice input.
- **Layouts** are defined as text; symbol pages and long-press letter alternatives included.
- **Emoji and kaomoji** with search (Russian and English), recent emoji.

### Voice & AI
- **Voice input** via the system `SpeechRecognizer`: live text, continuous dictation, an on-screen panel with buttons and an animated wave.
- **AI text editing** and next-word prediction:
  - OpenRouter;
  - any OpenAI-compatible API;
  - Google Gemini;
  - **local LLM** via MediaPipe `tasks-genai` — pick **any model file** from the phone (no extension or archive checks, no network downloads). Model files can be fetched from the ZKeys GitHub releases page; the model runs fully offline.
- Edits are applied with undo.

### Appearance
- Preset themes (Minimal, Liquid Glass, Frosted Glass and more) and a custom theme: colours, corner radii, gradient or image background.
- Custom font (`.ttf`) and letter size.
- Snow and stars on the keyboard (particles, twinkle, wind) — toggled in settings.
- 100% local: no telemetry switches, no analytics, no cloud sync.
- **Three interface styles** — **Minimal** (deep dark cards, crimson accent), **Liquid Glass** (translucent dark glass, luminous orbs, hairline specular rims) and **Frosted Glass** (light milky frosted panels over a soft pastel backdrop). Switch them right from the welcome screen, the home page, **Themes** or **Appearance**; each style also selects a matching keyboard theme.
- **Any accent colour** — pick one of 12 swatches or any custom colour in **Themes → Main colour**; the whole interface (cards, switches, chips, highlights, FAB) recolours instantly.
- **29 keyboard themes** — Minimal, Liquid Glass, Frosted Glass, Ocean Glass, Sunset Glass, Graphite, Midnight Blue, Nord, Dracula, Sakura, Mint, Coffee, Solarized Light, Cyberpunk, Lavender, Paper, Neon Green, AMOLED Red and more, plus your own themes.
- **Fixed keyboard window** — no more distorted layout after switching from another IME; theme, glass blur, sizes and insets are refreshed when the keyboard appears.
- **Working Appearance screen** — live keyboard preview, inline height/font sliders, one-hand mode, floating keyboard mode, system insets and the **Liquid Glass** switch that turns the whole keyboard into dark liquid glass; all of these are actually applied to the keyboard.
- **First-launch welcome screen** — explains what ZKeys can do, lets you pick a style, set up suggestions / swipe typing / the number row and then walks through enabling the keyboard in three steps.
- **Redesigned glass settings** — gradient backgrounds with glowing orbs, glass cards with top gloss and specular rims, styled dialogs, switches, chips, theme previews and the floating try-it button; search and the try-it field are still there.
- **New adaptive app icon** — a glass keycap with the Z mark and glowing orbs; all in-app icons are still drawn in code.
- All icons are drawn in code; the app pulls in no extra resources.

### Other
- **Input log** — an optional local keylogger for reviewing what you typed. **Off by default**, enabled only manually in settings. Stored in `files/input_log.json`, retention is configurable (hour / day / week / month / forever), with rewind, copy and clear.
- Crash diagnostics: uncaught exceptions go to `files/crash.txt`, and on failure the app shows an error screen.
- Next-word suggestions work without a dictionary too, thanks to built-in frequent collocations.

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 🗂️ Project layout

### File map

`app/src/main/java/com/zkeys/keyboard/`

| File | What's inside |
|---|---|
| `KeyboardService.kt` | The heart: `InputMethodService`. Input state (language, shift, symbol page, curWord), key handling, suggestions, panels (tile menu, language, clipboard, AI, emoji + search), voice panel, swipe typing, "erase all" + restore, AI editing with undo |
| `KeyboardView.kt` | Canvas keyboard (no child Views). Multi-touch (`Ptr` per finger), long press, letter alternatives, swipe typing (threshold, 2 fingers, `Trail` line), the "Erase all" button above Backspace, spacebar swipe, `letterMap()` for the decoder |
| `Swipe.kt` | `Words` (loads dictionaries from assets) and `SwipeDecoder` (Chamfer distance from the finger path to the word polyline over key centres + letter order + frequency) |
| `Voice.kt` | `VoiceController` (SpeechRecognizer, live text, continuous dictation) and `VoiceView` (dictation screen: ⌨ ✓ 🗑, text, animated dot wave) |
| `VoiceActivity.kt` | Invisible activity: requests `RECORD_AUDIO` (`EXTRA_PERM`) or falls back to the system speech window |
| `SnowView.kt` | Snow/stars (particles, twinkle, wind). Does not intercept touches; animates only while the window is visible |
| `Emoji.kt` | `EmojiData` (`assets/emoji.tsv`, filtered by `Paint.hasGlyph`, ru+en search), `Kaomoji` (categories), `EmojiPanel` (ABC, search, 😀/(^_^) toggle, ⌫, tabs, grid) |
| `Panels.kt` | `FlowLayout`, pills (`Pill`/`Section`/`Panels.build`), tile menu `Panels.menu` (like a launcher) |
| `Bars.kt` | `ToolbarView` (text navigation row), `StripView` (word suggestions, AI pill, menu, emoji) |
| `Layouts.kt` | Layouts as text (one line = one row), `Key`, key types `T_*`, parser, symbol pages |
| `Theme.kt` | `Theme` (schema values ↔ JSON), `Fonts` (system + custom `.ttf`), `Presets` (Minimal, Liquid Glass, Frosted Glass and more), `ThemeBg` (gradient/image background) |
| `Schema.kt` | **Single source of settings**: `Schema.theme` (stored inside the theme) and `Schema.behavior` (stored separately, prefix `b_`). The settings UI is generated from the schema itself |
| `Prefs.kt` | SharedPreferences `zkeys`: behavior, theme (JSON), languages, AI, recent emoji, `bgStamp`/`fontStamp` |
| `SettingsActivity.kt` | Glass settings in three styles, custom `LogoView`/`FabView`/`StyleTileView`: home with the style switcher, `FeatureCard` carousel and `QuickTile`, screens Languages, Themes, Appearance, Sound & vibration, Keys, Text input, Gestures & voice, Top bar, Personalization, Help, About, AI editor, Snow, Font, Custom layout, first-launch `welcome` onboarding (feature tour + style picker + quick setup + 3 IME steps), search, try-it field |
| `GlassUi.kt` | `UiStyle` (`MINIMAL`, `LIQUID`, `FROSTED`), `UiPalette` design tokens, `GlassBackdropDrawable`, `GlassCardDrawable`, `AccentDrawable` — the shared glass look used by settings, welcome, dialogs and previews |
| `Dict.kt` | Personal dictionary (word suggestions + user words for swipe, `learnedWords()`) |
| `InputLog.kt` | Input log (`Prefs "logOn"`, off by default): writes typed (`'i'`) and deleted (`'d'`) characters to `filesDir/input_log.json`, 2 s batching, retention `logKeep`, `removeAt`/`rewindLast`/`clear`/`fullText` |
| `AiClient.kt` | AI HTTP client (OpenRouter / OpenAI-compatible / Gemini) |
| `LocalLlm.kt` | Local LLM (MediaPipe `tasks-genai`): any model file copied into `filesDir/models`, no network download and no strict format filter; AI provider #3 "Local" |
| `Icons.kt` | All icons are drawn in code: `Icons.draw(canvas, "name", cx, cy, size, paint)` |
| `spatial/SpatialKeyCorrection.kt` | `KeyboardModel` (key centres, neighbourhood, substitution cost), `SpatialKeyCorrection.resolve` (weighted distance + dynamic hitbox `expectedNextChar`), `neighborLetters` |
| `engine/Models.kt` | `Candidate`, `SuggestionResult` (center/left/right), `CandidateKind` |
| `engine/Trie.kt` | Prefix tree with maxWeight per subtree, best-first top-K continuations |
| `engine/SymSpell.kt` | Deletion index + weighted Damerau–Levenshtein distance (neighbouring keys are cheaper) |
| `engine/NgramModel.kt` | In-memory bigrams/trigrams (up to 8 continuations per key) |
| `engine/BuiltinNgrams.kt` | Built-in frequent ru/en collocations |
| `engine/DictionaryDb.kt` | SQLite `filesDir/dict/dict_<lang>.db`: words/bigrams/trigrams/meta, imports `dict_<lang>.json`, copies `dict_<lang>.db`, seeds from `words_<lang>.txt`, upsert for self-learning |
| `engine/SuggestionEngine.kt` | Coroutine engine: `suggest`, `predictNext`, `learnCommit`, SQLite write queue |
| `ui/SuggestionStrip.kt` | Compose suggestion strip: 3 candidates (the centre one is the most likely), menu/AI/emoji buttons, the "Fix" pill |
| `ui/ComposeStripView.kt` | View wrapper around ComposeView with a StripView API; `ImeLifecycleOwner` for the IME (no Activity) |

### Resources & dictionaries

- `app/src/main/assets/words_<lang>.txt` — words in descending frequency (ru 30k, en 25k, others 15–18k; generated from `wordfreq`).
- `app/src/main/assets/emoji.tsv` — emoji (up to Unicode 15.1; from `emojibase-data`), format `group \t emoji \t name \t search words`.
- Optional dictionaries `dict_<lang>.json` / `dict_<lang>.db` — format described in [`docs/DICTIONARY_FORMAT.md`](docs/DICTIONARY_FORMAT.md), generator — [`tools/build_dict.py`](tools/build_dict.py).

### Data flow

- **Settings** → `Prefs` → `onSharedPreferenceChanged` listener in the service → `refreshAll()` (theme, snow, panels, layout).
- **Touch** → `KeyboardView.onTouchEvent` → `findKey` (spatial correction) → `Listener` (`onKeyAt` with coordinates → `onKey`, `onLongKey`, `onLangStep`, `onCursorSteps`, `onSwipe`, `onRetract`, `onClearAll`) → `KeyboardService`.
- **Suggestions** → `typeText`/`onDelete`/`refreshContext` → `updateSuggestions` → `SuggestionEngine.suggest` in a coroutine (serial check so an old answer never overrides a newer one) → `SuggestionResult` → `ComposeStripView.setSuggestions`.
- **Neighbouring letters** → `KeyboardView.neighborLetters(x,y)` → `lastTouchAlts` → `SuggestionEngine.suggest` (weighted last-letter variants).
- **Next word** → after a space, `requestNextWordPrediction` → `SuggestionEngine.predictNext` (bigrams/trigrams) + local LLM → `kv.expectedNextChar` for the dynamic hitbox.
- **Autocorrect** → off by default (`autoCorrect=false`); when enabled, `tryAutoCorrect` only takes `centerKind == TYPO_FIX`, leaves personal words/names alone; `onDelete` → `tryUndoFix` restores the original word.
- **Local LLM** → `Prefs.localModel` (`local://<file>`); default provider is 3. The file is chosen manually from storage (any format) and copied to `filesDir/models`; nothing is downloaded automatically.
- **Self-learning** → `commitLearn`/`learnWithContext` → `Dict.learn` + `SuggestionEngine.learnCommit` (word, bigram, trigram) → `Channel` queue → SQLite on `Dispatchers.IO`.
- **Swipe** → finger moves further than `swipeThreshold` dp → `startSwipe` (if the letter was already typed on touch, `onRetract` erases it and restores the state from `Snap`) → on release `onSwipe(xs, ys, n)` → `SwipeDecoder.decode` → word + space, alternatives in the suggestion strip.
- **Erase all** → hold Backspace ≥ `longPressMs` → bubble above the key → drag onto the bubble → `onClearAll` (text kept in `clearedText`, "↩ Bring text back").
- **Space** → swipe switches language/cursor/off; hold → voice/language list/nothing.
- **Voice** → `startVoicePanel` → without `RECORD_AUDIO` launches `VoiceActivity(EXTRA_PERM)`, the answer arrives via broadcast → full-height `VoiceView` panel.
- **Panels** → `showPanel(view, full)` replaces the keyboard (INVISIBLE), `hidePanel()` restores everything and stops voice/emoji search.
- **Emoji search** → `searchHost` between the suggestion strip and the keys; key presses go to `emojiQuery`.

### Adding a setting

- Add a `Prop` to `Schema.theme` (if it belongs to the theme) or `Schema.behavior`. Kinds: `n(...)` number, `b(...)` toggle, `ch(...)` choice, `c(...)` colour (theme only).
- Read it: `theme.num/bool/color/choice("id")` (themes) or `prefs.num/bool/choice("id")` (behavior). `KeyboardView.applyTheme/applyBehavior` read their own values.
- Show it in the UI: a page in `SettingsActivity` takes props by `group` (`themeProps(c, "Group")`) or by id list (`behavior(c, "id1", "id2")`). Settings search finds it by `label`/`desc` automatically.
- Themes: new props are picked up by `Theme.toJson/fromJson` automatically; old themes fall back to the default value.

### Notes and gotchas

- Do not allocate objects in `onDraw` (brushes/paths are reused).
- Touch input (`instant`) types the letter immediately; swipe compensates via `onRetract`.
- `setLayout()` in `KeyboardView` calls `cancelAll()` — after a language switch the current touches are reset (that is why swipe language switching fires once per touch).
- Strings in `Kaomoji` are raw `"""` without the `$` character.
- New icons: add a `case` in `Icons.draw`, use only simple primitives (lines, circles, arcs).
- Compose in an IME: `ComposeStripView` sets `ViewTreeLifecycleOwner`/`SavedStateRegistryOwner`/`ViewModelStoreOwner` itself; `destroy()` is called from `KeyboardService.onDestroy`. Don't remove these dependencies from `app/build.gradle.kts`.
- Smart typing settings: `spatialFix`, `dynamicHitbox`, `ngramPredict`, `selfLearn` ("Smart typing" group in `Schema.behavior`).
- Files in `/files`: `bg.jpg` (background image), `font.ttf` (custom font), `dict.txt` (legacy dictionary), `dict/dict_<lang>.db` (suggestion engine SQLite), `input_log.json`, `crash.txt`, `models/`.

### Testing on a phone

The code hasn't been run on a phone yet: visual parameters (tile sizes, wave animation, snow) are worth tuning on-site through settings. The build is verified in GitHub Actions (`assembleRelease`).

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 🔒 Privacy

- The keyboard sends typed text nowhere, except when you **yourself** tap "Fix"/prediction and a cloud AI provider is selected in settings. The local provider never downloads anything and works only with the file you chose (then the request goes to OpenRouter / an OpenAI-compatible service / Gemini).
- By default a local model file is used: you pick it yourself from the phone and it stays in private app storage — nothing is downloaded from the network.
- The input log is stored only on the device and only if enabled manually.
- The only permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `RECORD_AUDIO` (voice input only).

## ⚖️ License

Released under the **GNU General Public License v3.0 or later** — see [`LICENSE`](LICENSE).

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>
<p align="center">
  <sub>🖤 <b>ZKeys</b> · GPL-3.0-or-later · made with ♥ and Liquid Glass</sub>
</p>

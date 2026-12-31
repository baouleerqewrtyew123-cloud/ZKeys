<div align="center">

**Русский** · [English](README.md)

</div>

<div align="center">
  <img src="assets/hero-ru.svg" width="100%" alt="ZKeys — клавиатура для Android на Kotlin, нарисованная кодом">
</div>

<p align="center">
  <a href="https://github.com/zzchhczz/ZKeys/releases/latest"><img src="https://img.shields.io/badge/DOWNLOAD-APK%201.2-171013?style=for-the-badge&logo=android&logoColor=ff4d6d" alt="Скачать APK 1.2"></a>
  <a href="https://github.com/zzchhczz/ZKeys/actions/workflows/build.yml"><img src="https://github.com/zzchhczz/ZKeys/actions/workflows/build.yml/badge.svg" alt="Build APK"></a>
  <br>
  <img src="https://img.shields.io/badge/KOTLIN-171013?style=for-the-badge&logo=kotlin&logoColor=f5e6e9" alt="Kotlin">
  <img src="https://img.shields.io/badge/COMPOSE-171013?style=for-the-badge&logo=jetpackcompose&logoColor=f5e6e9" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/ANDROID-8.0%20%E2%86%92%2016-171013?style=for-the-badge&logo=android&logoColor=f5e6e9" alt="Android 8.0 → 16">
  <img src="https://img.shields.io/badge/VERSION-1.2-171013?style=for-the-badge&logo=git&logoColor=f5e6e9" alt="Версия 1.2">
  <img src="https://img.shields.io/badge/LICENSE-GPL--3.0--or--later-171013?style=for-the-badge&logo=opensourceinitiative&logoColor=f5e6e9" alt="Лицензия GPL-3.0-or-later">
</p>

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

**ZKeys** — открытая клавиатура (IME) для Android, написанная на Kotlin. Весь интерфейс клавиш и панелей нарисован кодом на `Canvas` (без XML-вёрсток), верхняя панель подсказок — на Jetpack Compose (`ComposeStripView` + `SuggestionStrip`). Без рекламы, без принудительной отправки данных наружу.

- Минимальная версия: Android 8.0 (API 26)
- Цель: Android 16 (API 36)
- Пакет: `com.zkeys.keyboard`
- Лицензия: **GPL-3.0-or-later**

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 📥 Как скачать и установить

### Готовый APK (релиз)
Скачайте `ZKeys-1.2.apk` со страницы [**Releases**](https://github.com/zzchhczz/ZKeys/releases/latest), разрешите установку из неизвестных источников и установите.

### Свежая сборка из GitHub Actions
1. Откройте вкладку [**Actions**](https://github.com/zzchhczz/ZKeys/actions) → последний успешный запуск **Build & Release APK**.
2. Скачайте артефакт **`ZKeys-apk`** и распакуйте — внутри `app-release.apk`.
3. Установите APK.
4. Включите клавиатуру: **Настройки → Система → Языки и ввод → Экранная клавиатура → Управление клавиатурами → ZKeys**, затем выберите её как текущую.

> Release-APK подписывается debug-ключом, чтобы его можно было поставить сразу, без настройки подписи. Для публикации в магазинах нужен собственный release-ключ.
> Workflow собирает debug- и release-APK, прикладывает оба к артефакту запуска и публикует GitHub Release при пуше тега `v*`. В APK внутри 4 ABI (arm64-v8a, armeabi-v7a, x86, x86_64), поэтому он весит ~53 МБ — основную часть занимает локальная LLM-библиотека MediaPipe.

### Сборка из исходников
Требования: JDK 17 и Android SDK с `platforms;android-36` и `build-tools;36.0.0` (Gradle 8.14.3 скачает wrapper сам при первой сборке — нужен интернет).

**Быстрее всего — готовый скрипт** (сам находит JDK и Android SDK, при необходимости создаёт `local.properties`, собирает APK и кладёт его в `dist/`):

```bash
./build.sh          # debug APK в dist/
./build.sh release  # release APK в dist/
```
```bat
build.bat           :: Windows: debug APK в dist\
build.bat release   :: Windows: release APK в dist\
```

Вручную: `./gradlew assembleDebug` / `./gradlew assembleRelease` (APK в `app/build/outputs/apk/`), либо откройте проект в Android Studio и выберите **Build → Build APK(s)**.

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## ✨ Возможности

### Ввод
- **Свайп-ввод** (в том числе двумя пальцами), настраиваемая линия следа; словарь на 7 языках (`ru`, `en`, `uk`, `de`, `fr`, `es`, `tr`).
- **Умный ввод**:
  - защита от промахов — взвешенное расстояние до центров соседних клавиш;
  - динамический хитбокс для следующей буквы;
  - быстрый движок подсказок: `Trie` + `SymSpell` + `SQLite` + N-граммы (би- и триграммы);
  - самообучение на введённых словах и связках;
  - панель подсказок на Compose с тремя кандидатами (центральный — самый вероятный);
  - автоисправление и точка по двойному пробелу **выключены по умолчанию**, включаются в настройках; автоисправление не трогает личные слова и имена, а Backspace отменяет замену.
- **«Стереть всё»** — удержать Backspace, потянуть палец на появившийся пузырь; текст сохраняется, в строке подсказок появляется «↩ Вернуть текст».
- **Смена языка** свайпом по пробелу или касанием краёв (`‹ ›`), удержание пробела — голосовой ввод.
- **Раскладки** задаются текстом, есть страницы символов, альтернативы букв по долгому нажатию.
- **Эмодзи и каомодзи** с поиском (русский и английский), недавние эмодзи.

### Голос и ИИ
- **Голосовой ввод** через системный `SpeechRecognizer`: живой текст, непрерывная диктовка, экран с кнопками и анимированной волной.
- **ИИ-правка текста** и предсказание следующего слова:
  - OpenRouter;
  - любой OpenAI-совместимый API;
  - Google Gemini;
  - **локальная LLM** через MediaPipe `tasks-genai` — выбирается **любой файл модели** с телефона (без проверок расширения и архива, без скачиваний из сети). Файлы моделей можно взять на странице релизов ZKeys на GitHub; модель работает полностью офлайн.
- Правка применяется с возможностью отмены.

### Внешний вид
- **Три стиля интерфейса** — **Minimal** (глубокие тёмные карточки, малиновый акцент), **Liquid Glass** (тёмное полупрозрачное стекло, светящиеся сферы и тонкие блики) и **Frosted Glass** (светлые молочные панели на пастельном фоне). Переключаются прямо с экрана приветствия, с главной, в разделах **Темы** и **Внешний вид**; каждый стиль подбирает подходящую тему клавиатуры.
- **Любой основной цвет** — 12 готовых оттенков или свой цвет в **Темы → Основной цвет**; весь интерфейс (карточки, переключатели, чипы, акценты, плавающая кнопка) перекрашивается сразу.
- **29 тем клавиатуры** — Minimal, Liquid Glass, Frosted Glass, Ocean Glass, Sunset Glass, Graphite, Midnight Blue, Nord, Dracula, Sakura, Mint, Coffee, Solarized Light, Cyberpunk, Lavender, Paper, Neon Green, AMOLED Red и другие, плюс свои темы.
- **Исправлено окно клавиатуры** — после переключения с другой клавиатуры больше нет кривой вёрстки: тема, размытие стекла, размеры и отступы обновляются при появлении.
- **Рабочий экран «Внешний вид»** — живое превью клавиатуры, ползунки высоты и шрифта прямо в карточке, режим одной руки, плавающий режим клавиатуры, системные отступы и тумблер **Liquid Glass**, который включает тёмное жидкое стекло на всей клавиатуре; все настройки реально применяются.
- **Приветственный экран при первом запуске** — рассказывает, что умеет ZKeys, предлагает выбрать стиль, быстро настроить подсказки / свайп-ввод / ряд цифр и по шагам включает клавиатуру в системе.
- **Переработанные стеклянные настройки** — фон с градиентом и светящимися сферами, стеклянные карточки с бликом и ободом, оформленные диалоги, переключатели, чипы, превью тем и плавающая кнопка проверки клавиатуры; поиск и пробное поле на месте.
- **Новая адаптивная иконка приложения** — стеклянная клавиша с буквой Z и светящимися сферами; все иконки внутри приложения по-прежнему нарисованы кодом.
- Готовые темы (Minimal, Liquid Glass, Frosted Glass и другие) и своя тема: цвета, скругления, фон-градиент или картинка.
- Свой шрифт (`.ttf`) и размер букв.
- Снег и звёзды на клавиатуре (частицы, мерцание, ветер) — включается в настройках.
- Полностью локально: никаких тумблеров телеметрии, аналитики и облачной синхронизации.

### Прочее
- **Журнал ввода** — опциональный локальный кейлоггер для просмотра набранного. **По умолчанию выключен**, включается только вручную в настройках. Хранится в `files/input_log.json`, срок хранения настраивается (час / сутки / неделя / месяц / всегда), есть перемотка назад, копирование и очистка.
- Диагностика падений: необработанные исключения пишутся в `files/crash.txt`, а при ошибке на экране приложения показывается экран ошибки.
- Подсказки следующего слова работают и без словаря — за счёт встроенных частых связок.

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 🗂️ Устройство проекта

### Карта файлов

`app/src/main/java/com/zkeys/keyboard/`

| Файл | Что внутри |
|---|---|
| `KeyboardService.kt` | Сердце: `InputMethodService`. Состояние ввода (язык, shift, страница символов, curWord), реакция на клавиши, подсказки, панели (меню-плитки, язык, буфер, ИИ, эмодзи + поиск), голосовая панель, свайп-ввод, «стереть всё» + возврат, ИИ-правка с отменой |
| `KeyboardView.kt` | Клавиатура на Canvas (без дочерних View). Мультитач (`Ptr` на палец), долгое нажатие, альтернативы букв, свайп-ввод (порог, 2 пальца, линия `Trail`), кнопка «Стереть всё» над Backspace, свайп по пробелу, `letterMap()` для декодера |
| `Swipe.kt` | `Words` (загрузка словарей из assets) и `SwipeDecoder` (Chamfer-дистанция линии пальца до ломаной слова по центрам клавиш + порядок букв + частота) |
| `Voice.kt` | `VoiceController` (SpeechRecognizer, живой текст, непрерывная диктовка) и `VoiceView` (экран диктовки: ⌨ ✓ 🗑, текст, анимированная волна из точек) |
| `VoiceActivity.kt` | Невидимая активность: запрос `RECORD_AUDIO` (`EXTRA_PERM`) или запасное системное окно речи |
| `SnowView.kt` | Снег/звёзды (частицы, мерцание, ветер). Не перехватывает касания; анимируется только пока окно видно |
| `Emoji.kt` | `EmojiData` (`assets/emoji.tsv`, фильтр по `Paint.hasGlyph`, поиск ru+en), `Kaomoji` (категории), `EmojiPanel` (ABC, поиск, переключатель 😀/(^_^), ⌫, вкладки, сетка) |
| `Panels.kt` | `FlowLayout`, пилюли (`Pill`/`Section`/`Panels.build`), меню-плитки `Panels.menu` (как «лаунчер») |
| `Bars.kt` | `ToolbarView` (ряд навигации по тексту), `StripView` (подсказки слов, пилюля ИИ, меню, эмодзи) |
| `Layouts.kt` | Раскладки как текст (строка = ряд), `Key`, типы клавиш `T_*`, парсер, страницы символов |
| `Theme.kt` | `Theme` (значения по схеме ↔ JSON), `Fonts` (системные + свой `.ttf`), `Presets` (Minimal, Liquid Glass, Frosted Glass и другие), `ThemeBg` (фон-градиент/картинка) |
| `Schema.kt` | **Единый источник настроек**: `Schema.theme` (хранится в теме) и `Schema.behavior` (хранится отдельно, префикс `b_`). По схеме UI настроек строится сам |
| `Prefs.kt` | SharedPreferences `zkeys`: поведение, тема (JSON), языки, ИИ, эмодзи-недавние, штампы `bgStamp`/`fontStamp` |
| `SettingsActivity.kt` | Стеклянные настройки в трёх стилях, свои `LogoView`/`FabView`/`StyleTileView`: главная с переключателем стиля, каруселью `FeatureCard` и `QuickTile`, экраны Языки, Темы, Внешний вид, Звук и вибрация, Клавиши, Ввод текста, Жесты и голос, Верхняя панель, Персонализация, Помощь, О приложении, ИИ-редактор, Снег, Шрифт, Своя раскладка, приветствие `welcome` (что умеет + выбор стиля + быстрая настройка + 3 шага включения клавиатуры), поиск, пробное поле |
| `GlassUi.kt` | `UiStyle` (`MINIMAL`, `LIQUID`, `FROSTED`), токены `UiPalette`, `GlassBackdropDrawable`, `GlassCardDrawable`, `AccentDrawable` — общий стеклянный стиль настроек, приветствия, диалогов и превью |
| `Dict.kt` | Личный словарь (подсказки слов + слова пользователя для свайпа, `learnedWords()`) |
| `InputLog.kt` | Журнал ввода (`Prefs "logOn"`, по умолчанию выключен): пишет набранное (`'i'`) и стёртое (`'d'`) в `filesDir/input_log.json`, склейка в 2 с, срок хранения `logKeep`, `removeAt`/`rewindLast`/`clear`/`fullText` |
| `AiClient.kt` | HTTP-клиент ИИ (OpenRouter / OpenAI-совместимый / Gemini) |
| `LocalLlm.kt` | Локальная LLM (MediaPipe `tasks-genai`): любой файл модели копируется в `filesDir/models`, без скачивания из сети и без строгой проверки формата; провайдер ИИ №3 «Локально» |
| `Icons.kt` | Все иконки нарисованы кодом: `Icons.draw(canvas, "имя", cx, cy, size, paint)` |
| `spatial/SpatialKeyCorrection.kt` | `KeyboardModel` (центры клавиш, соседство, стоимость замены), `SpatialKeyCorrection.resolve` (взвешенное расстояние + динамический хитбокс `expectedNextChar`), `neighborLetters` |
| `engine/Models.kt` | `Candidate`, `SuggestionResult` (center/left/right), `CandidateKind` |
| `engine/Trie.kt` | Префиксное дерево с maxWeight в поддереве, best-first top-K продолжений |
| `engine/SymSpell.kt` | Индекс удалений + взвешенное расстояние Дамерау–Левенштейна (соседние клавиши дешевле) |
| `engine/NgramModel.kt` | Биграммы/триграммы в памяти (до 8 продолжений на ключ) |
| `engine/BuiltinNgrams.kt` | Встроенные частые связки ru/en |
| `engine/DictionaryDb.kt` | SQLite `filesDir/dict/dict_<lang>.db`: words/bigrams/trigrams/meta, импорт `dict_<lang>.json`, копирование `dict_<lang>.db`, посев из `words_<lang>.txt`, upsert для самообучения |
| `engine/SuggestionEngine.kt` | Корутинный движок: `suggest`, `predictNext`, `learnCommit`, очередь записи в SQLite |
| `ui/SuggestionStrip.kt` | Compose-панель подсказок: 3 кандидата (центр — самый вероятный), кнопки меню/ИИ/эмодзи, пилюля «Исправить» |
| `ui/ComposeStripView.kt` | View-обёртка над ComposeView с API StripView; `ImeLifecycleOwner` для IME (без Activity) |

### Ресурсы и словари

- `app/src/main/assets/words_<lang>.txt` — слова по убыванию частоты (ru 30k, en 25k, остальные 15–18k; сгенерированы из `wordfreq`).
- `app/src/main/assets/emoji.tsv` — эмодзи (до Unicode 15.1; из `emojibase-data`), формат `группа \t эмодзи \t имя \t слова поиска`.
- Опциональные словари `dict_<lang>.json` / `dict_<lang>.db` — формат описан в [`docs/DICTIONARY_FORMAT.ru.md`](docs/DICTIONARY_FORMAT.ru.md), генератор — [`tools/build_dict.py`](tools/build_dict.py).

### Потоки данных

- **Настройки** → `Prefs` → слушатель `onSharedPreferenceChanged` в сервисе → `refreshAll()` (тема, снег, панели, раскладка).
- **Касание** → `KeyboardView.onTouchEvent` → `findKey` (пространственная коррекция) → `Listener` (`onKeyAt` с координатами → `onKey`, `onLongKey`, `onLangStep`, `onCursorSteps`, `onSwipe`, `onRetract`, `onClearAll`) → `KeyboardService`.
- **Подсказки** → `typeText`/`onDelete`/`refreshContext` → `updateSuggestions` → `SuggestionEngine.suggest` в корутине (serial-проверка, чтобы старый ответ не перебил новый) → `SuggestionResult` → `ComposeStripView.setSuggestions`.
- **Соседние буквы** → `KeyboardView.neighborLetters(x,y)` → `lastTouchAlts` → `SuggestionEngine.suggest` (варианты последней буквы с весами).
- **Следующее слово** → после пробела `requestNextWordPrediction` → `SuggestionEngine.predictNext` (биграммы/триграммы) + локальная LLM → `kv.expectedNextChar` для динамического хитбокса.
- **Автозамена** → по умолчанию выключена (`autoCorrect=false`); при включении `tryAutoCorrect` берёт только `centerKind == TYPO_FIX`, не трогает личные слова/имена; `onDelete` → `tryUndoFix` возвращает исходное слово.
- **Локальная LLM** → `Prefs.localModel` (`local://<файл>`); провайдер по умолчанию 3. Файл выбирается вручную из памяти (любой формат) и копируется в `filesDir/models`; ничего не скачивается автоматически.
- **Самообучение** → `commitLearn`/`learnWithContext` → `Dict.learn` + `SuggestionEngine.learnCommit` (слово, биграмма, триграмма) → очередь `Channel` → SQLite на `Dispatchers.IO`.
- **Свайп** → палец сдвинулся дальше `swipeThreshold` dp → `startSwipe` (если буква уже напечаталась по касанию — `onRetract` стирает её и возвращает состояние из `Snap`) → при отпускании `onSwipe(xs, ys, n)` → `SwipeDecoder.decode` → слово + пробел, альтернативы в строке подсказок.
- **Стереть всё** → удержание Backspace ≥ `longPressMs` → пузырь над клавишей → палец на пузырь → `onClearAll` (текст в `clearedText`, «↩ Вернуть текст»).
- **Пробел** → свайп меняет язык/курсор/выключено, удержание → голос/список языков/ничего.
- **Голос** → `startVoicePanel` → при отсутствии `RECORD_AUDIO` запускает `VoiceActivity(EXTRA_PERM)`, ответ приходит broadcast'ом → панель `VoiceView` на всю высоту клавиатуры.
- **Панели** → `showPanel(view, full)` подменяет клавиатуру (INVISIBLE), `hidePanel()` возвращает всё и глушит голос/поиск эмодзи.
- **Поиск эмодзи** → `searchHost` между строкой подсказок и клавишами; нажатия клавиш уходят в `emojiQuery`.

### Добавление настройки

- Добавить `Prop` в `Schema.theme` (если должна уезжать в тему) или `Schema.behavior`. Вид: `n(...)` число, `b(...)` переключатель, `ch(...)` выбор, `c(...)` цвет (только в теме).
- Прочитать: `theme.num/bool/color/choice("id")` (темы) или `prefs.num/bool/choice("id")` (поведение). `KeyboardView.applyTheme/applyBehavior` читают свои значения.
- Показать в UI: страница в `SettingsActivity` берёт props по `group` (`themeProps(c, "Группа")`) или по списку id (`behavior(c, "id1", "id2")`). Поиск настроек находит её сам по `label`/`desc`.
- Темы: новые props подхватываются `Theme.toJson/fromJson` автоматически; старые темы берут значение по умолчанию.

### Заметки и подводные камни

- В `onDraw` не создавать объекты (кисти/пути переиспользуются).
- Ввод по касанию (`instant`) печатает букву сразу; свайп это компенсирует через `onRetract`.
- `setLayout()` в `KeyboardView` вызывает `cancelAll()` — после смены языка текущие касания сбрасываются (поэтому смена языка свайпом срабатывает один раз за касание).
- Строки в `Kaomoji` — сырые `"""` без символа `$`.
- Новые иконки: добавить `case` в `Icons.draw`, использовать только простые примитивы (линии, круги, дуги).
- Compose в IME: `ComposeStripView` сам выставляет `ViewTreeLifecycleOwner`/`SavedStateRegistryOwner`/`ViewModelStoreOwner`; `destroy()` зовётся из `KeyboardService.onDestroy`. Не убирать эти зависимости из `app/build.gradle.kts`.
- Настройки умного ввода: `spatialFix`, `dynamicHitbox`, `ngramPredict`, `selfLearn` (группа «Умный ввод» в `Schema.behavior`).
- Файлы в `/files`: `bg.jpg` (фон-картинка), `font.ttf` (свой шрифт), `dict.txt` (старый словарь), `dict/dict_<lang>.db` (SQLite движка подсказок), `input_log.json`, `crash.txt`, `models/`.

### Тестирование на телефоне

Код на телефоне ещё не запускался: визуальные параметры (размеры плиток, анимация волны, снег) стоит подкрутить по месту через настройки. Сборка проверяется в GitHub Actions (`assembleRelease`).

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 🔒 Приватность

- Клавиатура не отправляет набранный текст никуда, кроме случаев, когда вы **сами** нажали «Исправить»/предсказание и в настройках выбран облачный ИИ-провайдер (тогда запрос уходит в OpenRouter / OpenAI-совместимый сервис / Gemini).
- По умолчанию используется локальная модель: файл вы выбираете сами с телефона, он хранится в приватной памяти приложения — из сети ничего не скачивается.
- Журнал ввода хранится только на устройстве и только если включён вручную.
- Единственные разрешения: `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `RECORD_AUDIO` (только для голосового ввода).

## ⚖️ Лицензия

Проект распространяется под лицензией **GNU General Public License v3.0 или новее** — см. [`LICENSE`](LICENSE).

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>
<p align="center">
  <sub>🖤 <b>ZKeys</b> · GPL-3.0-or-later · сделано с ♥ и Liquid Glass</sub>
</p>

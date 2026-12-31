package com.zkeys.keyboard

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.speech.SpeechRecognizer
import android.util.TypedValue
import android.widget.HorizontalScrollView
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.zkeys.keyboard.engine.CandidateKind
import com.zkeys.keyboard.engine.SuggestionEngine
import com.zkeys.keyboard.engine.SuggestionResult
import com.zkeys.keyboard.spatial.TouchPoint
import com.zkeys.keyboard.ui.ComposeStripView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max

class KeyboardService : InputMethodService(),
    KeyboardView.Listener, ToolbarView.Listener, StripView.Listener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private class Undo(val original: String, val result: String)
    private class Snap(val shift: Int, val manual: Boolean, val curWord: String, val lastTyped: String, val len: Int)

    private lateinit var prefs: Prefs
    private lateinit var dict: Dict
    private lateinit var engine: SuggestionEngine
    private lateinit var cm: ClipboardManager

    // Движок подсказок работает в корутинах; результат применяем только если
    // он всё ещё актуален для текущего набранного слова.
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var suggestionJob: Job? = null
    private var suggestionSerial = 0L
    private var lastSuggestion: SuggestionResult = SuggestionResult.EMPTY
    private var lastTouchAlts: List<Pair<Char, Float>> = emptyList()
    private var lastKeyTouch: TouchPoint? = null

    private var theme = Theme()
    private var ready = false
    private lateinit var outer: FrameLayout
    private lateinit var col: LinearLayout
    private lateinit var frame: FrameLayout
    private lateinit var panelHost: FrameLayout
    private lateinit var toolbar: ToolbarView
    private lateinit var strip: ComposeStripView
    private lateinit var kv: KeyboardView
    private lateinit var snow: SnowView
    private lateinit var searchHost: FrameLayout
    private var snowOver = false
    private var fullPanel = false
    private var emojiSearchOn = false
    private var emojiQuery = ""
    private var snap: Snap? = null
    private var swipeCands: List<String>? = null
    private var swipeWord = ""
    private var swipeSp = true
    private var clearedText: String? = null
    private var voice: VoiceController? = null
    private var pendingVoice = false

    // состояние ввода
    private var langIndex = 0
    private var page = 0 // 0 буквы, 1 и 2 символы
    private var shift = 0 // 0 выкл, 1 одна заглавная, 2 caps lock
    private var manualShift = false
    private var lastShiftTap = 0L
    private var lastSpaceTime = 0L
    private var curWord = ""
    private var lastTyped = ""
    private var selMode = false
    private var info: EditorInfo? = null
    private var isNumeric = false
    private var isPassword = false
    private var noSuggest = false
    private var actionId = EditorInfo.IME_ACTION_NONE
    private var noEnterAction = false
    private var inputSerial = 0
    private var panelOn = false
    private var aiBusy = false
    private var undo: Undo? = null
    private var undoFix: Fix? = null
    private var predicted: String? = null
    private var predicting = false
    private class Fix(val typed: String, val fixed: String)
    private var pendingText: String? = null
    private val clips = ArrayList<String>()

    private var bgBmp: Bitmap? = null
    private var bgStampLoaded = -1L

    private val refreshCtxRun = Runnable { refreshContext() }
    private val refreshAllRun = Runnable { refreshAll() }

    private val voiceRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            val t = i?.getStringExtra("text") ?: return
            val ic = currentInputConnection
            if (ic != null) ic.commitText("$t ", 1) else pendingText = "$t "
        }
    }

    private val permRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            val ok = i?.getBooleanExtra("granted", false) ?: false
            if (ok && pendingVoice) startVoicePanel() else if (!ok) toast("Без доступа к микрофону диктовка не работает")
            pendingVoice = false
        }
    }

    // ------------------------------------------------------------------ жизненный цикл

    override fun onCreate() {
        alive = true
        super.onCreate()
        prefs = Prefs.get(this)
        LocalLlm.init(this)
        dict = Dict.get(this)
        engine = SuggestionEngine(this)
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.addPrimaryClipChangedListener { grabClip() }
        val f = IntentFilter(VoiceActivity.ACTION)
        val f2 = IntentFilter(VoiceActivity.ACTION_PERM)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(voiceRx, f, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(permRx, f2, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(voiceRx, f)
            registerReceiver(permRx, f2)
        }
    }

    override fun onDestroy() {
        alive = false
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        try {
            unregisterReceiver(voiceRx)
            unregisterReceiver(permRx)
            voice?.stop()
        } catch (e: Exception) {
        }
        Thread { dict.save() }.start()
        suggestionJob?.cancel()
        uiScope.cancel()
        engine.close()
        if (::strip.isInitialized) strip.destroy()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        return try {
            buildInput()
        } catch (e: Throwable) {
            TextView(this).apply {
                text = "ZKeys: ошибка запуска\n" + e.toString()
                setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            }
        }
    }

    private fun buildInput(): View {
        val ctx = this
        toolbar = ToolbarView(ctx)
        strip = ComposeStripView(ctx)
        kv = KeyboardView(ctx)
        toolbar.listener = this
        strip.listener = this
        kv.listener = this

        panelHost = FrameLayout(ctx)
        panelHost.visibility = View.GONE
        frame = FrameLayout(ctx)
        frame.clipChildren = false
        frame.addView(kv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(panelHost, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.clipChildren = false
        col.clipToPadding = false
        col.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        searchHost = FrameLayout(ctx)
        searchHost.visibility = View.GONE
        col.addView(searchHost, 2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        snow = SnowView(ctx)
        outer = FrameLayout(ctx)
        outer.clipChildren = false
        outer.clipToPadding = false
        outer.addView(snow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        outer.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        outer.setOnApplyWindowInsetsListener { _, ins ->
            val b = if (!prefs.bool("sysInsets") || prefs.choice("navInset") == 1) 0
            else if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.navigationBars()).bottom
            else 0
            if (kv.extraBottom != b.toFloat()) {
                kv.extraBottom = b.toFloat()
                kv.requestLayout()
                kv.invalidate()
            }
            ins
        }
        ready = true
        refreshAll()
        return outer
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        if (!ready) return
        // После переключения с другой клавиатуры перечитываем тему, стекло, размеры и отступы,
        // иначе окно может остаться в старом/недонастроенном виде.
        refreshAll()
        outer.requestApplyInsets()
        info = editorInfo
        inputSerial++
        val it = editorInfo?.inputType ?: 0
        val cls = it and InputType.TYPE_MASK_CLASS
        val variation = it and InputType.TYPE_MASK_VARIATION
        isNumeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
        isPassword = (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        noSuggest = isPassword || (it and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 ||
            (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI)) || cls != InputType.TYPE_CLASS_TEXT
        val imeOpt = editorInfo?.imeOptions ?: 0
        actionId = imeOpt and EditorInfo.IME_MASK_ACTION
        noEnterAction = (imeOpt and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        page = 0
        shift = 0
        manualShift = false
        snap = null
        swipeCands = null
        clearedText = null
        selMode = false
        toolbar.selMode = false
        curWord = ""
        lastTyped = ""
        lastSuggestion = SuggestionResult.EMPTY
        lastTouchAlts = emptyList()
        lastKeyTouch = null
        suggestionSerial++
        kv.expectedNextChar = null
        hidePanel()
        kv.shift = 0
        applyLayout()
        refreshContext()
        val pt = pendingText
        if (pt != null) {
            currentInputConnection?.commitText(pt, 1)
            pendingText = null
        }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        Thread { dict.save() }.start()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (ready) {
            refreshAll()
            outer.requestApplyInsets()
        }
        grabClip()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        if (ready) hidePanel()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!ready) return
        // дебаунс: IPC к приложению только когда набор на паузе, чтобы не тормозить ввод
        outer.removeCallbacks(refreshCtxRun)
        outer.postDelayed(refreshCtxRun, 45)
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (!ready) return
        if (key == null || key == "theme" || key.startsWith("b_") || key == "langs" || key == "customLayout" || key == "bgStamp" || key == "fontStamp") {
            outer.removeCallbacks(refreshAllRun)
            outer.post(refreshAllRun)
        }
    }

    // ------------------------------------------------------------------ оформление и раскладка

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()
    // TODO: после смены шрифта пересчитывать высоту подсказок

    private fun loadBg(): Bitmap? {
        val f = File(filesDir, "bg.jpg")
        if (!f.exists()) {
            bgBmp = null
            bgStampLoaded = -1L
            return null
        }
        val stamp = prefs.bgStamp
        if (stamp != bgStampLoaded || bgBmp == null) {
            bgBmp = try {
                BitmapFactory.decodeFile(f.path)
            } catch (e: Throwable) {
                null
            }
            bgStampLoaded = stamp
        }
        return bgBmp
    }

    private fun refreshAll() {
        if (!ready) return
        theme = prefs.theme()
        val float = prefs.bool("floatMode")
        val bgBitmap = loadBg()
        outer.background = if (float) ColorDrawable(Color.TRANSPARENT) else ThemeBg(theme, bgBitmap)
        col.background = if (float) ThemeBg(theme, bgBitmap, dp(22f).toFloat()) else null
        val fpad = if (float) dp(5f) else 0
        col.setPadding(fpad, fpad, fpad, fpad)
        toolbar.theme = theme
        strip.theme = theme
        kv.theme = theme
        kv.applyBehavior(prefs)
        snow.config(theme)
        if (snowOver != theme.bool("snowOver") && theme.bool("snow")) {
            snowOver = theme.bool("snowOver")
            outer.removeView(snow)
            if (snowOver) outer.addView(snow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            else outer.addView(snow, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        applyBars()

        val oh = prefs.choice("oneHand")
        val lp = col.layoutParams as FrameLayout.LayoutParams
        if (oh == 0) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.START
        } else {
            lp.width = (resources.displayMetrics.widthPixels * prefs.num("oneHandWidth") / 100f).toInt()
            lp.gravity = if (oh == 1) Gravity.START else Gravity.END
        }
        if (float) {
            lp.width = (resources.displayMetrics.widthPixels * 0.92f).toInt()
            lp.gravity = Gravity.CENTER_HORIZONTAL
        }
        lp.topMargin = if (float) dp(6f) else 0
        lp.bottomMargin = if (float) dp(8f) else 0
        col.layoutParams = lp
        outer.requestApplyInsets()

        try {
            if (Build.VERSION.SDK_INT >= 31) {
                window.window?.setBackgroundBlurRadius(if (theme.bool("glass")) theme.num("glassBlur").toInt() else 0)
            }
        } catch (e: Throwable) {
        }
        applyLayout()
        updateStrip()
    }

    private fun applyBars() {
        val hide = fullPanel || emojiSearchOn
        toolbar.visibility = if (!hide && prefs.bool("toolbar")) View.VISIBLE else View.GONE
        strip.visibility = if (!hide && prefs.bool("strip")) View.VISIBLE else View.GONE
    }

    private fun langDefs(): List<Layouts.Def> {
        val custom = prefs.customLayout
        val l = prefs.langs.mapNotNull { Layouts.byId(it, custom) }
        return if (l.isEmpty()) listOf(Layouts.builtin[0]) else l
    }

    private fun applyLayout() {
        if (!ready) return
        val defs = langDefs()
        if (langIndex >= defs.size) langIndex = 0
        val def = defs[langIndex]
        var body = when {
            isNumeric -> Layouts.parse(Layouts.NUMERIC)
            page == 1 -> Layouts.parse(Layouts.SYM1)
            page == 2 -> Layouts.parse(Layouts.SYM2)
            else -> Layouts.parse(def.rows)
        }
        if (body.isEmpty()) body = Layouts.parse(Layouts.builtin[0].rows)
        val withNum = !isNumeric && page == 0 && prefs.bool("numberRow")
        val rows = if (withNum) listOf(Layouts.numRowKeys()) + body else body
        kv.langTitle = def.title
        kv.abcLabel = if (def.cyr) "АБВ" else "ABC"
        kv.enterLabel = enterLabelFor()
        kv.swipeEnabled = page == 0 && !isNumeric && !noSuggest
        kv.setLayout(rows, withNum)
        kv.shift = shift
        engine.preload(currentLangCode())
    }

    private fun enterLabelFor(): String? {
        if (noEnterAction) return null
        return when (actionId) {
            EditorInfo.IME_ACTION_GO -> "Вперёд"
            EditorInfo.IME_ACTION_SEARCH -> "Поиск"
            EditorInfo.IME_ACTION_SEND -> "Отпр."
            EditorInfo.IME_ACTION_NEXT -> "Далее"
            EditorInfo.IME_ACTION_DONE -> "Готово"
            EditorInfo.IME_ACTION_PREVIOUS -> "Назад"
            else -> null
        }
    }

    private fun isCyr(): Boolean = langDefs().getOrNull(langIndex)?.cyr ?: true

    // ------------------------------------------------------------------ контекст, подсказки

    private fun refreshContext() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(32, 0)?.toString() ?: ""
        val sc0 = swipeCands
        if (sc0 != null && !before.endsWith(swipeWord + (if (swipeSp) " " else ""))) swipeCands = null
        if (clearedText != null && before.isNotEmpty()) clearedText = null
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || before[i - 1] == '\'')) i--
        curWord = before.substring(i)
        lastTyped = before.takeLast(2)
        if (curWord.isEmpty()) {
            lastTouchAlts = emptyList()
            lastKeyTouch = null
        }
        if (prefs.bool("autoCap") && shift != 2 && !manualShift && !isNumeric && !isPassword && page == 0) {
            val caps = ic.getCursorCapsMode(info?.inputType ?: 0)
            val want = if (caps != 0) 1 else 0
            if (want != shift) {
                shift = want
                kv.shift = shift
            }
        }
        updateSuggestions()
    }

    private fun updateSuggestions() {
        if (!ready) return
        strip.fixLabel = if (prefs.bool("fixPill") && !isPassword) prefs.prompts().getOrNull(prefs.aiFix)?.first ?: "ИИ" else null
        if (!prefs.bool("suggest") || noSuggest) {
            strip.setSuggestions(emptyList(), false)
            kv.expectedNextChar = null
            return
        }
        val sc = swipeCands
        if (sc != null && curWord.isEmpty()) {
            strip.setSuggestions(sc, true)
            kv.expectedNextChar = null
            return
        }
        if (clearedText != null && curWord.isEmpty()) {
            strip.setSuggestions(listOf(RESTORE), false)
            kv.expectedNextChar = null
            return
        }
        val typed = curWord.isNotEmpty()
        if (typed) {
            // Мгновенный ответ из старого словаря, чтобы панель не мигала,
            // затем уточняем результат движком в корутине.
            val fallback = ArrayList<String>(5)
            fallback.add(curWord)
            fallback.addAll(dict.suggest(curWord, 4))
            strip.setSuggestions(fallback.take(4), true)
            kv.expectedNextChar = null
            requestEngineSuggestions(curWord)
        } else {
            val list = ArrayList<String>(5)
            predicted?.let { list.add(it) }
            list.addAll(if (isCyr()) Dict.startersRu else Dict.startersEn)
            strip.setSuggestions(list.take(4), false)
            kv.expectedNextChar = null
            if (prefs.bool("ngramPredict")) requestNextWordPrediction()
        }
    }

    private fun currentLangCode(): String =
        Words.langCode(langDefs().getOrNull(langIndex)?.id ?: "ru")

    /** Последние слова перед курсором (хронологически, последнее — в конце). */
    private fun contextWordsBeforeCursor(): List<String> {
        val ic = currentInputConnection ?: return emptyList()
        var before = ic.getTextBeforeCursor(240, 0)?.toString() ?: return emptyList()
        if (curWord.isNotEmpty() && before.endsWith(curWord)) before = before.dropLast(curWord.length)
        return lastWords(before, 2)
    }

    private fun lastWords(text: String, n: Int): List<String> {
        val out = ArrayList<String>(n)
        var i = text.length
        while (i > 0 && out.size < n) {
            while (i > 0 && !text[i - 1].isLetter() && text[i - 1] != '\'') i--
            val end = i
            while (i > 0 && (text[i - 1].isLetter() || text[i - 1] == '\'')) i--
            if (end > i) {
                val w = text.substring(i, end).lowercase()
                if (w.isNotEmpty()) out.add(0, w)
            }
        }
        return out
    }

    private fun requestEngineSuggestions(prefix: String) {
        val serial = ++suggestionSerial
        suggestionJob?.cancel()
        val lang = currentLangCode()
        val ctxWords = contextWordsBeforeCursor()
        val alts = lastTouchAlts
        val model = kv.keyboardModel()
        suggestionJob = uiScope.launch {
            val res = try {
                engine.suggest(prefix, lang, ctxWords, alts, model, 3)
            } catch (e: Throwable) {
                SuggestionResult.EMPTY
            }
            if (serial != suggestionSerial || prefix != curWord || !ready) return@launch
            lastSuggestion = res
            applySuggestionResult(res)
        }
    }

    private fun applySuggestionResult(res: SuggestionResult) {
        if (res.isEmpty) {
            // Если движок не дал кандидатов, не стираем мгновенный fallback
            // для набираемого слова.
            if (curWord.isEmpty()) strip.setSuggestions(emptyList(), false)
            return
        }
        val list = ArrayList<String>(3)
        res.center?.let { list.add(it) }
        res.left?.let { list.add(it) }
        res.right?.let { list.add(it) }
        strip.setSuggestions(list, res.center == curWord && curWord.isNotEmpty())
        kv.expectedNextChar = if (curWord.isEmpty()) {
            res.center?.firstOrNull { it.isLetter() }?.lowercaseChar()
        } else {
            null
        }
    }

    private fun requestNextWordPrediction() {
        val serial = ++suggestionSerial
        suggestionJob?.cancel()
        val lang = currentLangCode()
        val ctxWords = contextWordsBeforeCursor()
        val prev2 = ctxWords.getOrNull(0)
        val prev1 = ctxWords.getOrNull(1)
        suggestionJob = uiScope.launch {
            val res = try {
                engine.predictNext(lang, prev2, prev1, 3)
            } catch (e: Throwable) {
                SuggestionResult.EMPTY
            }
            if (serial != suggestionSerial || curWord.isNotEmpty() || !ready) return@launch
            val ai = predicted
            val list = ArrayList<String>(4)
            if (ai != null && ai.isNotEmpty()) list.add(ai)
            res.center?.let { if (it !in list) list.add(it) }
            res.left?.let { if (it !in list) list.add(it) }
            res.right?.let { if (it !in list) list.add(it) }
            val hasPrediction = list.isNotEmpty()
            if (!hasPrediction) {
                list.addAll(if (isCyr()) Dict.startersRu else Dict.startersEn)
            }
            strip.setSuggestions(list.take(4), false)
            kv.expectedNextChar = if (hasPrediction) {
                list.firstOrNull()?.firstOrNull { it.isLetter() }?.lowercaseChar()
            } else {
                null
            }
        }
    }

    private fun updateStrip() = updateSuggestions()

    /** Автоисправление: после пробела заменяет неизвестное слово ближайшим из словаря. */
    private fun tryAutoCorrect(): Boolean {
        if (!prefs.bool("autoCorrect") || isPassword || noSuggest || isNumeric || emojiSearchOn) return false
        val ic = currentInputConnection ?: return false
        val typed = curWord
        if (typed.length < 4) return false
        // Не трогаем имена/названия компаний и слова из личного словаря.
        if (typed.drop(1).any { it.isUpperCase() }) return false
        if (dict.known(typed.lowercase())) return false
        val res = lastSuggestion
        val center = res.center
        // Автозамена только для явной опечатки (TYPO_FIX), а не для простого
        // продолжения слова и не для «похожего» слова из словаря.
        val candidate: String? = if (
            res.prefix.equals(typed, ignoreCase = true) &&
            res.centerKind == CandidateKind.TYPO_FIX &&
            center != null && center.isNotEmpty() &&
            !center.equals(typed, ignoreCase = true)
        ) {
            center
        } else {
            null
        }
        if (candidate == null) return false
        val fixed = if (typed[0].isUpperCase()) candidate.replaceFirstChar { it.uppercase() } else candidate
        if (fixed.equals(typed, ignoreCase = true)) return false
        if (ic.getTextBeforeCursor(typed.length, 0)?.toString() != typed) return false
        val ctx = contextWordsBeforeCursor()
        ic.beginBatchEdit()
        ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$fixed ", 1)
        ic.endBatchEdit()
        learnWithContext(fixed, ctx)
        undoFix = Fix(typed, fixed)
        curWord = ""
        lastTyped = "$fixed ".takeLast(2)
        snap = null
        swipeCands = null
        lastSuggestion = SuggestionResult.EMPTY
        suggestionSerial++
        updateSuggestions()
        return true
    }

    /** Backspace сразу после автоисправления возвращает исходное слово. */
    private fun tryUndoFix(): Boolean {
        val f = undoFix ?: return false
        undoFix = null
        val ic = currentInputConnection ?: return false
        val tail = f.fixed + " "
        if (ic.getTextBeforeCursor(tail.length, 0)?.toString() != tail) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        // Возвращаем исходное слово и оставляем пробел, чтобы не пришлось жать его снова.
        ic.commitText("${f.typed} ", 1)
        ic.endBatchEdit()
        curWord = ""
        lastTyped = "${f.typed} ".takeLast(2)
        lastSuggestion = SuggestionResult.EMPTY
        suggestionSerial++
        updateSuggestions()
        return true
    }

    private fun correctWord(typed: String): String? {
        val low = typed.lowercase()
        if (low.any { !it.isLetter() } || dict.known(low)) return null
        val vocab = Words.get(this, if (isCyr()) "ru" else "en")
        if (vocab.contains(low)) return null
        val maxD = if (low.length <= 4) 1 else 2
        var best: String? = null
        var bestD = maxD + 1
        for (c in vocab) {
            if (Math.abs(c.length - low.length) > maxD) continue
            val d = osa(low, c)
            if (d < bestD) { bestD = d; best = c; if (d == 1) break }
        }
        return best
    }

    /** Расстояние Дамерау–Левенштейна (с перестановкой соседних букв). */
    private fun osa(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j
        for (i in 1..n) for (j in 1..m) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[n][m]
    }

    /** Предсказание следующего слова локальной моделью: после пробела, в фоне, только если модель готова. */
    private fun triggerPredict() {
        if (!prefs.bool("aiPredict") || isPassword || predicting || aiBusy || prefs.aiProvider != 3 || !LocalLlm.isReady(prefs.aiUrl)) return
        val ic = currentInputConnection ?: return
        val ctx = ic.getTextBeforeCursor(300, 0)?.toString() ?: return
        if (ctx.isBlank() || !ctx.endsWith(" ")) return
        predicting = true
        val serial = inputSerial
        val url = prefs.aiUrl
        Thread {
            val w = try { LocalLlm.predictNext(url, ctx) } catch (e: Throwable) { null }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                predicting = false
                if (w != null && serial == inputSerial && curWord.isEmpty() && lastTyped.endsWith(" ")) {
                    predicted = w
                    updateSuggestions()
                }
            }
        }.start()
    }

    private fun learn(w: String) = commitLearn(w)

    private fun learnWithContext(w: String, ctx: List<String>) {
        if (noSuggest || w.length < 2) return
        dict.learn(w)
        if (prefs.bool("selfLearn")) {
            engine.learnCommit(w, currentLangCode(), ctx.getOrNull(0), ctx.getOrNull(1))
        }
    }

    private fun commitLearn(w: String) {
        if (noSuggest || w.length < 2) return
        learnWithContext(w, contextWordsBeforeCursor())
    }

    private fun contextBeforeCommittedWord(word: String): List<String> {
        val ic = currentInputConnection ?: return emptyList()
        var before = ic.getTextBeforeCursor(240, 0)?.toString() ?: return emptyList()
        before = before.trimEnd()
        if (word.isNotEmpty() && before.endsWith(word)) before = before.dropLast(word.length)
        return lastWords(before, 2)
    }

    override fun onSuggestion(s: String) {
        val ic = currentInputConnection ?: return
        if (s == RESTORE && clearedText != null) {
            ic.commitText(clearedText, 1)
            clearedText = null
            curWord = ""
            lastTyped = ""
            updateSuggestions()
            return
        }
        val sc = swipeCands
        if (sc != null && curWord.isEmpty() && s in sc) {
            if (s != swipeWord) {
                val ctx = contextBeforeCommittedWord(swipeWord)
                ic.beginBatchEdit()
                ic.deleteSurroundingText(swipeWord.length + (if (swipeSp) 1 else 0), 0)
                ic.commitText(if (swipeSp) "$s " else s, 1)
                ic.endBatchEdit()
                swipeWord = s
                learnWithContext(s, ctx)
                updateSuggestions()
            }
            return
        }
        val typedBefore = curWord
        val ctx = contextWordsBeforeCursor()
        ic.beginBatchEdit()
        if (curWord.isNotEmpty()) ic.deleteSurroundingText(curWord.length, 0)
        ic.commitText("$s ", 1)
        ic.endBatchEdit()
        if (typedBefore.isNotEmpty()) InputLog.add(this, 'd', typedBefore)
        InputLog.add(this, 'i', "$s ")
        learnWithContext(s, ctx)
        // Backspace сразу после выбора подсказки тоже вернёт набранное слово.
        if (typedBefore.isNotEmpty() && !s.equals(typedBefore, ignoreCase = true)) {
            undoFix = Fix(typedBefore, s)
        }
        curWord = ""
        lastTyped = s.takeLast(1) + " "
        manualShift = false
        lastSuggestion = SuggestionResult.EMPTY
        suggestionSerial++
        if (shift == 1) {
            shift = 0
            kv.shift = 0
        }
        updateSuggestions()
    }

    // ------------------------------------------------------------------ клавиши

    override fun onKeyAt(k: Key, alt: String?, x: Float, y: Float) {
        // Для символа из долгого нажатия координаты основной клавиши не подходят.
        lastKeyTouch = if (alt != null) null else TouchPoint(x, y)
        if (alt != null) lastTouchAlts = emptyList()
        onKey(k, alt)
    }

    override fun onKey(k: Key, alt: String?) {
        when (k.type) {
            T_CHAR -> typeText(alt ?: Layouts.cased(k.text, shift))
            T_SPACE -> onSpace()
            T_DEL -> onDelete()
            T_ENTER -> onEnter()
            T_SHIFT -> onShift()
            T_SYM -> {
                page = k.page
                applyLayout()
            }
            T_LANG -> {
                if (langDefs().size > 1) switchLang(1)
                else (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }
            T_MIC -> startVoicePanel()
            T_EMOJI -> showEmoji()
            T_TAB -> sendKey(KeyEvent.KEYCODE_TAB)
        }
    }

    override fun onLongKey(k: Key): Boolean {
        return when (k.type) {
            T_LANG -> {
                showLangPanel()
                true
            }
            T_SPACE -> when (prefs.choice("spaceHold")) {
                0 -> {
                    startVoicePanel()
                    true
                }
                1 -> {
                    showLangPanel()
                    true
                }
                else -> false
            }
            else -> false
        }
    }

    override fun onLangStep(dir: Int) = switchLang(dir)

    override fun onCursorSteps(n: Int) {
        val code = if (n < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val meta = selMeta()
        for (i in 0 until kotlin.math.abs(n)) sendKey(code, meta)
    }

    private fun switchLang(dir: Int) {
        val n = langDefs().size
        langIndex = ((langIndex + dir) % n + n) % n
        page = 0
        shift = 0
        manualShift = false
        applyLayout()
        updateSuggestions()
    }

    private fun typeText(s: String) {
        if (emojiSearchOn) {
            emojiQuery += s.lowercase()
            renderSearch()
            return
        }
        val ic = currentInputConnection ?: return
        if (s.isEmpty()) return
        snap = Snap(shift, manualShift, curWord, lastTyped, s.length)
        swipeCands = null
        clearedText = null
        predicted = null
        undoFix = null
        val c0 = s[0]
        val wordChar = s.length == 1 && (c0.isLetter() || (c0 == '\'' && curWord.isNotEmpty()))
        if (!wordChar && curWord.isNotEmpty()) commitLearn(curWord)
        // Запоминаем соседние буквы вокруг точки касания — движок учтёт их как варианты опечатки.
        if (s.length == 1 && c0.isLetter()) {
            val t = lastKeyTouch
            lastTouchAlts = if (prefs.bool("spatialFix") && t != null) kv.neighborLetters(t.x, t.y) else emptyList()
        } else {
            lastTouchAlts = emptyList()
        }
        ic.commitText(s, 1)
        InputLog.add(this, 'i', s)
        curWord = if (wordChar) curWord + s else ""
        lastTyped = (lastTyped + s).takeLast(2)
        manualShift = false
        if (shift == 1) {
            shift = 0
            kv.shift = 0
        }
        updateSuggestions()
    }

    private fun onSpace() {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        if (prefs.bool("doubleSpace") && now - lastSpaceTime < 450 && lastTyped.length == 2 &&
            lastTyped[1] == ' ' && lastTyped[0].isLetterOrDigit() && !isNumeric && !noSuggest
        ) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            lastTyped = ". "
            lastSpaceTime = 0
            curWord = ""
            updateSuggestions()
        } else {
            val corrected = tryAutoCorrect()
            if (!corrected) typeText(" ")
            // После автозамены не считаем это «первым пробелом» для двойного пробела.
            lastSpaceTime = if (corrected) 0 else now
            triggerPredict()
        }
        if (prefs.bool("autoCap") && !manualShift && shift == 0 && lastTyped.length == 2 &&
            lastTyped[1] == ' ' && ".!?".indexOf(lastTyped[0]) >= 0
        ) {
            shift = 1
            kv.shift = 1
        }
    }

    private fun onDelete() {
        predicted = null
        if (!emojiSearchOn && tryUndoFix()) return
        if (emojiSearchOn) {
            emojiQuery = emojiQuery.dropLast(1)
            renderSearch()
            return
        }
        swipeCands = null
        snap = null
        lastTouchAlts = emptyList()
        lastSuggestion = SuggestionResult.EMPTY
        val delChar = when {
            curWord.isNotEmpty() -> curWord.last().toString()
            lastTyped.isNotEmpty() -> lastTyped.last().toString()
            else -> ""
        }
        if (delChar.isNotEmpty()) InputLog.add(this, 'd', delChar)
        sendKey(KeyEvent.KEYCODE_DEL)
        if (curWord.isNotEmpty()) {
            curWord = curWord.dropLast(1)
            updateSuggestions()
        }
        lastTyped = lastTyped.dropLast(1)
    }

    private fun onEnter() {
        if (emojiSearchOn) {
            stopEmojiSearch(true)
            return
        }
        val ic = currentInputConnection ?: return
        if (curWord.isNotEmpty()) commitLearn(curWord)
        val multiline = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val act = actionId
        if (noEnterAction || act == EditorInfo.IME_ACTION_NONE || act == EditorInfo.IME_ACTION_UNSPECIFIED) {
            sendKey(KeyEvent.KEYCODE_ENTER)
            curWord = ""
            lastTyped = "\n"
            if (prefs.bool("autoCap") && multiline && shift != 2) {
                shift = 1
                kv.shift = 1
            }
            updateSuggestions()
        } else {
            ic.performEditorAction(act)
        }
    }

    private fun onShift() {
        val now = SystemClock.uptimeMillis()
        shift = when (shift) {
            0 -> 1
            1 -> if (now - lastShiftTap < 350) 2 else 0
            else -> 0
        }
        lastShiftTap = now
        manualShift = true
        kv.shift = shift
    }

    private fun sendKey(code: Int, meta: Int = 0) {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        val fl = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, fl))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, fl))
    }

    private fun selMeta() = if (selMode) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0

    private fun startVoice() {
        try {
            startActivity(Intent(this, VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            toast("Голосовой ввод недоступен")
        }
    }

    private fun speechLocale(): String = when (Words.langCode(langDefs().getOrNull(langIndex)?.id ?: "ru")) {
        "ru" -> "ru-RU"
        "uk" -> "uk-UA"
        "de" -> "de-DE"
        "fr" -> "fr-FR"
        "es" -> "es-ES"
        "tr" -> "tr-TR"
        else -> "en-US"
    }

    /** Диктовка прямо внутри клавиатуры: экран с живым текстом и анимацией. */
    private fun startVoicePanel() {
        if (isPassword) {
            toast("В полях пароля голосовой ввод отключён")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingVoice = true
            try {
                startActivity(Intent(this, VoiceActivity::class.java).putExtra(VoiceActivity.EXTRA_PERM, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                toast("Не удалось запросить доступ к микрофону")
            }
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            startVoice()
            return
        }
        hidePanel()
        val auto = prefs.bool("voiceAuto")
        lateinit var vv: VoiceView
        vv = VoiceView(this, theme, object : VoiceView.Callback {
            override fun onBack() = finishVoice(true)
            override fun onDone() = finishVoice(true)
            override fun onDiscard() {
                if (vv.text.isEmpty()) finishVoice(false) else {
                    voice?.clearText()
                }
            }
        })
        vv.hint = if (auto) "Говорите, расставлю запятые" else "Говорите…"
        showPanel(vv, true)
        val vc = VoiceController(this, object : VoiceController.Callback {
            override fun onText(text: String) {
                vv.message = null
                vv.text = text
            }

            override fun onLevel(rms: Float) = vv.level(rms)
            override fun onError(msg: String, needPermission: Boolean) {
                vv.message = msg
                vv.text = vv.text
                if (needPermission) {
                    pendingVoice = true
                    try {
                        startActivity(Intent(this@KeyboardService, VoiceActivity::class.java).putExtra(VoiceActivity.EXTRA_PERM, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                    }
                }
            }
        })
        voice = vc
        vc.start(speechLocale(), auto, prefs.bool("voiceCont"))
    }

    private fun finishVoice(commit: Boolean) {
        val text = voice?.finish() ?: ""
        voice = null
        hidePanel()
        val ic = currentInputConnection ?: return
        if (commit && text.isNotBlank()) {
            val pre = if (lastTyped.isNotEmpty() && !lastTyped.last().isWhitespace()) " " else ""
            ic.commitText("$pre$text ", 1)
            curWord = ""
            lastTyped = (lastTyped + text + " ").takeLast(2)
            updateSuggestions()
        }
    }

    // ------------------------------------------------------------------ свайп-ввод, стирание всего

    private fun applyCase(w: String): String = when {
        shift == 2 -> w.uppercase()
        shift == 1 -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    override fun onSwipe(xs: FloatArray, ys: FloatArray, n: Int) {
        val def = langDefs().getOrNull(langIndex) ?: return
        val words = Words.get(this, Words.langCode(def.id))
        val cands = SwipeDecoder.decode(words, dict.learnedWords(), kv.letterMap(), kv.keyUnit(), xs, ys, n)
        if (cands.isEmpty()) return
        if (emojiSearchOn) {
            emojiQuery = (emojiQuery + " " + cands[0]).trim()
            renderSearch()
            return
        }
        val ic = currentInputConnection ?: return
        val sp = prefs.bool("swipeSpace")
        val w = applyCase(cands[0])
        val ctx = contextWordsBeforeCursor()
        ic.beginBatchEdit()
        if (curWord.isNotEmpty() || (lastTyped.isNotEmpty() && lastTyped.last().isLetterOrDigit())) ic.commitText(" ", 1)
        ic.commitText(if (sp) "$w " else w, 1)
        ic.endBatchEdit()
        InputLog.add(this, 'i', if (sp) "$w " else w)
        learnWithContext(w, ctx)
        if (shift == 1) {
            shift = 0
            kv.shift = 0
        }
        manualShift = false
        curWord = ""
        lastTyped = (lastTyped + w + (if (sp) " " else "")).takeLast(2)
        snap = null
        clearedText = null
        lastTouchAlts = emptyList()
        lastSuggestion = SuggestionResult.EMPTY
        suggestionSerial++
        swipeWord = w
        swipeSp = sp
        swipeCands = cands.map { applyCase(it).let { c -> if (shift == 0 && w.isNotEmpty() && w[0].isUpperCase()) c.replaceFirstChar { x -> x.uppercase() } else c } }
        updateSuggestions()
    }

    override fun onRetract() {
        if (emojiSearchOn) {
            emojiQuery = emojiQuery.dropLast(1)
            renderSearch()
            return
        }
        val sn = snap ?: return
        snap = null
        currentInputConnection?.deleteSurroundingText(sn.len, 0)
        shift = sn.shift
        manualShift = sn.manual
        kv.shift = shift
        curWord = sn.curWord
        lastTyped = sn.lastTyped
        updateSuggestions()
    }

    override fun onClearAll() {
        val ic = currentInputConnection ?: return
        val b = ic.getTextBeforeCursor(100000, 0)?.toString() ?: ""
        val a = ic.getTextAfterCursor(100000, 0)?.toString() ?: ""
        val sel = ic.getSelectedText(0)?.toString() ?: ""
        val full = b + sel + a
        if (full.isEmpty()) return
        ic.beginBatchEdit()
        ic.finishComposingText()
        if (sel.isNotEmpty()) ic.commitText("", 1)
        ic.deleteSurroundingText(b.length, a.length)
        ic.endBatchEdit()
        InputLog.add(this, 'd', full)
        curWord = ""
        lastTyped = ""
        snap = null
        swipeCands = null
        lastTouchAlts = emptyList()
        lastSuggestion = SuggestionResult.EMPTY
        suggestionSerial++
        kv.expectedNextChar = null
        clearedText = full
        updateSuggestions()
    }

    // ------------------------------------------------------------------ панель навигации

    override fun onTool(id: String, long: Boolean) {
        val ic = currentInputConnection ?: return
        when (id) {
            "home" -> sendKey(KeyEvent.KEYCODE_MOVE_HOME, selMeta())
            "end" -> sendKey(KeyEvent.KEYCODE_MOVE_END, selMeta())
            "up" -> sendKey(KeyEvent.KEYCODE_DPAD_UP, selMeta())
            "down" -> sendKey(KeyEvent.KEYCODE_DPAD_DOWN, selMeta())
            "left" -> sendKey(KeyEvent.KEYCODE_DPAD_LEFT, selMeta())
            "right" -> sendKey(KeyEvent.KEYCODE_DPAD_RIGHT, selMeta())
            "select" -> {
                selMode = !selMode
                toolbar.selMode = selMode
            }
            "selall" -> ic.performContextMenuAction(android.R.id.selectAll)
            "copy" -> ic.performContextMenuAction(android.R.id.copy)
            "clip" -> if (long) showClipPanel() else ic.performContextMenuAction(android.R.id.paste)
        }
    }

    // ------------------------------------------------------------------ панели («пилюли»)

    private fun showPanel(v: View, full: Boolean = false) {
        stopEmojiSearch(false)
        val totalH = col.height
        fullPanel = full
        applyBars()
        panelHost.removeAllViews()
        panelHost.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val lp = panelHost.layoutParams
        lp.height = if (full) max(totalH, dp(260f)) else max(kv.height, dp(230f))
        panelHost.layoutParams = lp
        panelHost.visibility = View.VISIBLE
        kv.visibility = View.INVISIBLE
        panelOn = true
    }

    private fun hidePanel() {
        if (!ready) return
        voice?.stop()
        voice = null
        stopEmojiSearch(false)
        fullPanel = false
        applyBars()
        panelHost.visibility = View.GONE
        panelHost.removeAllViews()
        kv.visibility = View.VISIBLE
        panelOn = false
    }

    private fun back() = Pill("‹ Назад", false, { hidePanel() })

    override fun onMenu() {
        val ctx = this
        val oh = prefs.choice("oneHand")
        val tiles = listOf(
            Panels.Tile("sparkle", "ИИ") { showAiPanel() },
            Panels.Tile("translate", "Перевод") { quickTranslate() },
            Panels.Tile("mic", "Голос") { hidePanel(); startVoicePanel() },
            Panels.Tile("clip", "Буфер") { showClipPanel() },
            Panels.Tile("emoji", "Эмодзи") { showEmoji() },
            Panels.Tile("palette", "Темы") { showThemesPanel() },
            Panels.Tile("globe", "Язык") { showLangPanel() },
            Panels.Tile("gear", "Настройки") {
                hidePanel()
                startActivity(Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            Panels.Tile("snow", "Снег", theme.bool("snow")) {
                val t = prefs.theme()
                t.put("snow", !t.bool("snow"))
                prefs.themeJson = t.toJson()
                theme = t
                onMenu()
            },
            Panels.Tile("swipe", "Свайп", prefs.bool("swipeType")) {
                prefs.putBool("swipeType", !prefs.bool("swipeType"))
                onMenu()
            },
            Panels.Tile("onehand", "Одна рука", oh != 0) {
                prefs.putChoice("oneHand", (oh + 1) % 3)
                hidePanel()
            },
            Panels.Tile("down", "Скрыть") { requestHideSelf(0) }
        )
        showPanel(Panels.menu(this, theme, "Меню", tiles) { hidePanel() })
    }

    private fun quickTranslate() {
        val ic = currentInputConnection
        val t = (ic?.getSelectedText(0)?.toString()).let { if (it.isNullOrEmpty()) (ic?.getTextBeforeCursor(2000, 0)?.toString() ?: "") else it }
        val cyr = t.any { it in 'а'..'я' || it in 'А'..'Я' }
        val name = if (cyr) "На английский" else "На русский"
        val idx = prefs.prompts().indexOfFirst { it.first == name }
        if (idx >= 0) {
            hidePanel()
            runAi(idx)
        } else {
            showAiPanel()
        }
    }

    private fun showThemesPanel() {
        val themes = ArrayList<Pill>()
        for ((name, th) in Presets.list) themes.add(Pill(name, false, { setTheme(th) }))
        val ut = prefs.userThemes()
        val keys = ut.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            themes.add(Pill("★ $name", false, { setTheme(Theme.fromJson(ut.optString(name))) }))
        }
        showPanel(Panels.build(this, theme, listOf(Pill("‹ Меню", false, { onMenu() })), listOf(Section("Тема", themes))))
    }

    private fun setTheme(th: Theme) {
        prefs.themeJson = th.toJson()
        hidePanel()
    }

    private fun showLangPanel() {
        val pills = langDefs().mapIndexed { i, d ->
            Pill(d.title, i == langIndex, {
                langIndex = i
                page = 0
                shift = 0
                hidePanel()
                applyLayout()
                updateSuggestions()
            })
        }
        showPanel(Panels.build(this, theme, listOf(back()), listOf(Section("Язык и раскладка", pills))))
    }

    private fun showClipPanel() {
        val header = listOf(back(), Pill("Очистить", false, {
            clips.clear()
            showClipPanel()
        }))
        val pills = clips.map { c ->
            Pill(c.replace("\n", " ").take(40), false, {
                currentInputConnection?.commitText(c, 1)
                hidePanel()
            })
        }
        val title = if (clips.isEmpty()) "Буфер пуст — скопируйте текст" else "Недавно скопировано"
        showPanel(Panels.build(this, theme, header, listOf(Section(title, pills))))
    }

    private fun grabClip() {
        try {
            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            if (!t.isNullOrBlank()) {
                clips.remove(t)
                clips.add(0, t)
                while (clips.size > 30) clips.removeAt(clips.size - 1)
            }
        } catch (e: Exception) {
        }
    }

    private fun recordRecent(e: String) {
        val l = ArrayList(prefs.emojiRecent.split(" ").filter { it.isNotEmpty() })
        l.remove(e)
        l.add(0, e)
        prefs.emojiRecent = l.take(24).joinToString(" ")
    }

    private fun pickEmoji(e: String) {
        currentInputConnection?.commitText(e, 1)
        recordRecent(e)
        curWord = ""
        swipeCands = null
    }

    private fun showEmoji() {
        val rec = prefs.emojiRecent.split(" ").filter { it.isNotEmpty() }
        showPanel(
            EmojiPanel.build(
                this, theme, rec,
                EmojiPanel.Callbacks({ e -> pickEmoji(e) }, { hidePanel() }, { startEmojiSearch() }, { onDelete() })
            )
        )
    }

    private fun startEmojiSearch() {
        panelHost.visibility = View.GONE
        panelHost.removeAllViews()
        kv.visibility = View.VISIBLE
        panelOn = false
        fullPanel = false
        emojiSearchOn = true
        emojiQuery = ""
        applyBars()
        searchHost.visibility = View.VISIBLE
        renderSearch()
    }

    private fun stopEmojiSearch(backToEmoji: Boolean) {
        if (!emojiSearchOn) return
        emojiSearchOn = false
        searchHost.visibility = View.GONE
        searchHost.removeAllViews()
        applyBars()
        if (backToEmoji) showEmoji()
    }

    private fun renderSearch() {
        searchHost.removeAllViews()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(10f), dp(6f), dp(10f), dp(4f))
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = android.view.Gravity.CENTER_VERTICAL
        val q = TextView(this)
        q.text = "🔍  " + (if (emojiQuery.isEmpty()) "Печатайте: сердце, смех, кот…" else emojiQuery + "▏")
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        q.setTextColor(if (emojiQuery.isEmpty()) theme.color("hintText") else theme.color("keyText"))
        top.addView(q, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val x = TextView(this)
        x.text = "✕"
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        x.setTextColor(theme.color("hintText"))
        x.setPadding(dp(14f), dp(6f), dp(6f), dp(6f))
        x.setOnClickListener { stopEmojiSearch(true) }
        top.addView(x)
        box.addView(top)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val list: List<String> = if (emojiQuery.isBlank()) {
            prefs.emojiRecent.split(" ").filter { it.isNotEmpty() }
        } else EmojiData.search(this, emojiQuery).map { it.e }
        for (e in list) {
            val tv = TextView(this)
            tv.text = e
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            tv.setTextColor(Color.BLACK)
            tv.setPadding(dp(7f), dp(2f), dp(7f), dp(2f))
            tv.setOnClickListener { pickEmoji(e) }
            row.addView(tv)
        }
        if (list.isEmpty() && emojiQuery.isNotBlank()) {
            val tv = TextView(this)
            tv.text = "Ничего не найдено"
            tv.setTextColor(theme.color("hintText"))
            row.addView(tv)
        }
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(row)
        box.addView(hs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46f)))
        searchHost.addView(box)
    }

    // ------------------------------------------------------------------ ИИ

    override fun onAi() = showAiPanel()

    override fun onEmoji() = showEmoji()

    override fun onFix() {
        runAi(prefs.aiFix)
    }

    private fun showAiPanel() {
        val ic = currentInputConnection
        val hasSel = !ic?.getSelectedText(0).isNullOrEmpty()
        val header = ArrayList<Pill>()
        header.add(back())
        if (undo != null) header.add(Pill("↩ Отменить правку", false, { performUndo() }))
        header.add(Pill("⚙ Промпты", false, {
            hidePanel()
            startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }))
        val prompts = prefs.prompts()
        val pills = prompts.mapIndexed { i, p ->
            Pill(if (aiBusy) "…" else p.first, i == prefs.aiFix, { runAi(i) })
        }
        val title = (if (hasSel) "Обрабатывается: выделенный текст" else "Обрабатывается: весь текст поля") +
            (if (aiBusy) " · работаю…" else "")
        showPanel(Panels.build(this, theme, header, listOf(Section(title, if (aiBusy) emptyList() else pills))))
    }

    private fun runAi(idx: Int) {
        if (aiBusy) return
        val ic = currentInputConnection ?: return
        if (isPassword) {
            toast("В полях пароля ИИ отключён")
            return
        }
        val prompts = prefs.prompts()
        if (idx !in prompts.indices) return
        val cfg = AiClient.cfg(prefs)
        if (cfg.provider != 3 && cfg.key.isBlank()) {
            toast("Добавьте API-ключ: ZKeys → ИИ")
            return
        }
        val sel = ic.getSelectedText(0)?.toString()
        val whole = sel.isNullOrEmpty()
        var before = ""
        var after = ""
        val text: String
        if (whole) {
            before = ic.getTextBeforeCursor(20000, 0)?.toString() ?: ""
            after = ic.getTextAfterCursor(20000, 0)?.toString() ?: ""
            text = before + after
        } else {
            text = sel!!
        }
        if (text.isBlank()) {
            toast("Нет текста для обработки")
            return
        }
        if (cfg.provider == 3 && text.length > 1000) {
            toast("Для локальной модели выделите фрагмент до 1000 символов")
            return
        }
        aiBusy = true
        strip.busy = true
        if (panelOn) showAiPanel()
        val serial = inputSerial
        val user = "Инструкция: " + prompts[idx].second + "\n\nТекст:\n" + text
        AiClient.call(cfg, prefs.aiSystem, user) { res, err ->
            aiBusy = false
            strip.busy = false
            val ic2 = currentInputConnection
            if (err != null || res == null) {
                toast("Ошибка ИИ: $err")
            } else if (serial != inputSerial || ic2 == null) {
                toast("Поле ввода сменилось — правка не применена")
            } else {
                val same = if (whole) ic2.getTextBeforeCursor(before.length, 0)?.toString() == before
                else ic2.getSelectedText(0)?.toString() == text
                if (!same) {
                    toast("Текст изменился — правка не применена")
                } else {
                    ic2.beginBatchEdit()
                    if (whole) ic2.deleteSurroundingText(before.length, after.length)
                    ic2.commitText(res, 1)
                    ic2.endBatchEdit()
                    undo = Undo(text, res)
                    curWord = ""
                    lastTyped = res.takeLast(2)
                }
            }
            if (panelOn) showAiPanel()
        }
    }

    private fun performUndo() {
        val u = undo ?: return
        val ic = currentInputConnection ?: return
        val now = ic.getTextBeforeCursor(u.result.length, 0)?.toString()
        if (now != u.result) {
            toast("Нельзя отменить: текст изменился")
            return
        }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(u.result.length, 0)
        ic.commitText(u.original, 1)
        ic.endBatchEdit()
        undo = null
        if (panelOn) showAiPanel()
    }

    private var modelToastShown = false

    /**
     * Встроенная локальная LLM (SmolLM-135M, ~159 МБ) скачивается сама при первом
     * запуске клавиатуры по Wi-Fi. На мобильном трафике не качаем — можно нажать
     * «Скачать» в настройках ZKeys → ИИ → Локально.
     */
    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** Сервис клавиатуры создан системой (клавиатура включена и выбрана). */
        @Volatile
        var alive = false

        private const val RESTORE = "↩ Вернуть текст"
    }
}

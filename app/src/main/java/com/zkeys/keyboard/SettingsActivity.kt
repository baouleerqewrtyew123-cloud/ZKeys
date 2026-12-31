package com.zkeys.keyboard

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private fun mixColor(c1: Int, c2: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    return Color.argb(
        (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * k).roundToInt(),
        (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).roundToInt(),
        (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).roundToInt(),
        (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).roundToInt()
    )
}

/**
 * Настройки ZKeys в тёмном монохромном стиле: главный экран с каруселью возможностей,
 * «популярными настройками» и списком разделов; у каждого раздела свой экран с крупным
 * заголовком, карточками и переключателями. Бренд, тексты и логотип — свои (ZKeys).
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var topBack: View
    private lateinit var topLogo: View
    private lateinit var topTitle: TextView
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var bottomBar: FrameLayout
    private lateinit var searchBox: EditText
    private lateinit var welcomeBtn: TextView
    private var welcomeAction: (() -> Unit)? = null
    private lateinit var logHost: LinearLayout
    private lateinit var testOverlay: LinearLayout
    private lateinit var testBox: EditText
    private val uiHandler = Handler(Looper.getMainLooper())
    private var imeWatch: Runnable? = null
    private var lastImeKey = ""
    private var cur = Theme()
    private var bgBmp: Bitmap? = null
    private var page = "home"
    private var lastPage = "home"
    private var suppressSearch = false
    private var langQuery = ""

    private var welcomeStep = -1
    private lateinit var searchPill: LinearLayout
    private lateinit var fabView: FabView

    /** Текущая палитра стиля (Minimal / Liquid Glass / Frosted Glass). */
    private val pal: UiPalette get() = GlassUi.palette(UiStyle.from(prefs.uiStyle), prefs.uiAccent, prefs.glassLevel)
    private val BG: Int get() = pal.bgBottom
    private val WELCOME_BG: Int get() = pal.bgBottom
    private val CARD: Int get() = pal.cardAvg
    private val TILE: Int get() = pal.tile
    private val CHIP: Int get() = pal.chipBg
    private val FG: Int get() = pal.text
    private val DIM: Int get() = pal.dim
    private val FAINT: Int get() = pal.faint
    private val ACC: Int get() = pal.accent
    private val DIV: Int get() = pal.divider
    private val ICON_BG: Int get() = pal.iconBg
    private val ICON_FG: Int get() = pal.iconFg

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density
    private fun vlp(bottom: Int = 0, top: Int = 0) = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        bottomMargin = bottom
        topMargin = top
    }
    private fun rounded(color: Int, r: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = r
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /** Диалог в стеклянном стиле текущей палитры. */
    private fun AlertDialog.Builder.showGlass(): AlertDialog {
        val act = this@SettingsActivity
        val d = create()
        val p = act.pal
        d.setOnShowListener {
            val win = d.window
            val bg = GlassUi.card(act, p, 28f, p.dialogBg)
            win?.setBackgroundDrawable(InsetDrawable(bg, act.dp(10f)))
            win?.decorView?.let { act.styleDialogView(it, p) }
        }
        d.show()
        return d
    }

    private fun styleDialogView(v: View, p: UiPalette) {
        when {
            v is SeekBar -> {
                v.progressTintList = ColorStateList.valueOf(p.accent)
                v.thumbTintList = ColorStateList.valueOf(p.accent)
            }
            v is EditText -> {
                v.setTextColor(p.text)
                v.setHintTextColor(p.dim)
            }
            v is TextView -> {
                val cn = v.javaClass.name
                if (cn.contains("Button")) {
                    v.setTextColor(p.accent)
                    v.isAllCaps = false
                    v.typeface = Typeface.DEFAULT_BOLD
                } else {
                    v.setTextColor(p.text)
                }
            }
            v is ViewGroup -> for (i in 0 until v.childCount) styleDialogView(v.getChildAt(i), p)
        }
    }

    /** Отклик на нажатие: лёгкое сжатие строки/плитки, как в живых интерфейсах. */
    private fun pressable(v: View, scale: Float = 0.97f): View {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(scale).scaleY(scale).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(170).start()
            }
            false
        }
        return v
    }

    /** Появление содержимого страницы: сдвиг снизу + плавное проявление. */
    private fun animateContentIn() {
        content.animate().cancel()
        content.alpha = 0f
        content.translationY = dpf(22f)
        content.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator(1.6f)).start()
        topTitle.animate().cancel()
        topTitle.alpha = 0f
        topTitle.animate().alpha(1f).setDuration(260).start()
    }

    /** Пульс-«попукивание» при переключении. */
    private fun pop(v: View) {
        v.animate().cancel()
        v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).setInterpolator(DecelerateInterpolator()).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
        }.start()
    }

    // ------------------------------------------------------------------ элементы

    private fun tv(text: String, size: Float, color: Int = FG, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GlassUi.card(this@SettingsActivity, pal, 24f)
        setPadding(dp(16f), dp(2f), dp(16f), dp(2f))
        elevation = dpf(if (pal.isLight) 3f else 1.5f)
    }

    private fun addCard(c: View, bottom: Int = dp(12f)) {
        content.addView(c, vlp(bottom))
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(DIV)
        layoutParams = LinearLayout.LayoutParams(MATCH, dp(1f))
    }

    private fun cardOf(vararg rows: View): LinearLayout {
        val c = card()
        for ((i, r) in rows.withIndex()) {
            c.addView(r)
            if (i != rows.size - 1) c.addView(divider())
        }
        return c
    }

    private fun bigTitle(s: String) {
        content.addView(tv(s, 31f, FG, bold = true).apply {
            setPadding(dp(8f), dp(20f), dp(8f), dp(18f))
        }, vlp())
    }

    private fun labelView(s: String) = tv(s, 11.5f, ACC, bold = true).apply {
        letterSpacing = 0.14f
        setPadding(dp(8f), dp(18f), dp(8f), dp(10f))
    }

    private fun header(s: String) {
        content.addView(labelView(s), vlp())
    }

    private fun caption(s: String) = tv(s, 13f, DIM).apply {
        setLineSpacing(dpf(2f), 1f)
    }

    private fun label(s: String) = tv(s, 13f, DIM).apply {
        setPadding(0, dp(10f), 0, dp(4f))
    }

    // ---- строки карточек ----

    private fun toggleRow(title: String, desc: String?, value: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14f), 0, dp(14f))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 18f))
        if (!desc.isNullOrEmpty()) {
            col.addView(tv(desc, 13f, DIM).apply {
                setPadding(0, dp(4f), 0, 0)
                setLineSpacing(dpf(2f), 1f)
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(14f) })
        val tg = ToggleView(this, pal, value) { v -> onChange(v) }
        row.addView(tg, LinearLayout.LayoutParams(dp(58f), dp(36f)))
        row.setOnClickListener { tg.setChecked(!tg.isOn) }
        return pressable(row, 0.985f)
    }

    /** Переключатель настройки из Schema.behavior. */
    private fun bToggle(id: String, title: String? = null, desc: String? = null): View {
        val p = Schema.byId.getValue(id)
        val d = desc ?: p.desc.ifEmpty { null }
        return toggleRow(title ?: p.label, d, prefs.bool(id)) { v -> prefs.putBool(id, v) }
    }

    /** Строка-значение: заголовок + подпись, по нажатию циклично меняет вариант из схемы. */
    private fun choiceTapRow(id: String): View {
        val p = Schema.byId.getValue(id)
        val sub = tv(p.options[prefs.choice(id).coerceIn(0, p.options.size - 1)].replaceFirstChar { it.lowercase() }, 13f, DIM)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(14f))
        }
        row.addView(tv(p.label, 18f))
        row.addView(sub.apply { setPadding(0, dp(4f), 0, 0) })
        row.setOnClickListener {
            val n = (prefs.choice(id) + 1) % p.options.size
            prefs.putChoice(id, n)
            sub.text = p.options[n].replaceFirstChar { it.lowercase() }
            sub.animate().alpha(0.2f).setDuration(70).withEndAction { sub.animate().alpha(1f).setDuration(160).start() }.start()
        }
        return pressable(row, 0.985f)
    }

    private fun tapRow(title: String, sub: String? = null, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(14f))
        }
        row.addView(tv(title, 18f))
        if (!sub.isNullOrEmpty()) row.addView(tv(sub, 13f, DIM).apply { setPadding(0, dp(4f), 0, 0) })
        row.setOnClickListener { onClick() }
        return pressable(row, 0.985f)
    }

    private fun fmtNum(p: Prop, v: Float): String {
        val n = if (p.step < 1f) String.format(Locale.US, "%.2f", v) else v.roundToInt().toString()
        return when {
            p.unit.isEmpty() -> n
            p.unit == "%" -> "$n%"
            else -> "$n ${p.unit}"
        }
    }

    /** Строка-ползунок поведения: заголовок, значение, по нажатию — диалог с SeekBar. */
    private fun sliderRow(id: String, title: String? = null): View {
        val p = Schema.byId.getValue(id)
        val value = tv(fmtNum(p, prefs.num(id)), 13f, DIM).apply { setPadding(0, dp(3f), 0, 0) }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(14f))
        }
        row.addView(tv(title ?: p.label, 18f))
        row.addView(value)
        row.setOnClickListener {
            val steps = ((p.max - p.min) / p.step).roundToInt().coerceAtLeast(1)
            val sb = SeekBar(this)
            sb.max = steps
            sb.progress = ((prefs.num(id) - p.min) / p.step).roundToInt().coerceIn(0, steps)
            sb.progressTintList = ColorStateList.valueOf(pal.accent)
            sb.thumbTintList = ColorStateList.valueOf(pal.accent)
            val lbl = tv(fmtNum(p, prefs.num(id)), 17f, FG, bold = true).apply { gravity = Gravity.CENTER }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(22f), dp(16f), dp(22f), dp(4f))
                addView(lbl, vlp(dp(4f)))
                addView(sb)
            }
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) {
                    val v = p.min + pr * p.step
                    lbl.text = fmtNum(p, v)
                    value.text = fmtNum(p, v)
                    prefs.putNum(id, v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            AlertDialog.Builder(this).setTitle(title ?: p.label).setView(box).setPositiveButton("Готово", null).showGlass()
        }
        return pressable(row, 0.985f)
    }

    // ---- диалоги / поля ----

    private fun infoDialog(title: String, text: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("Понятно", null).showGlass()
    }

    private fun pillField(hint: String, onChange: (String) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.pill(this@SettingsActivity, pal)
            setPadding(dp(16f), 0, dp(14f), 0)
        }
        box.addView(IconView(this@SettingsActivity, "search", DIM, 20f), LinearLayout.LayoutParams(dp(20f), dp(20f)))
        val e = EditText(this).apply {
            this.hint = hint
            setHintTextColor(DIM)
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            setSingleLine(true)
            setPadding(dp(10f), 0, 0, 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = onChange(s.toString())
            })
        }
        box.addView(e, LinearLayout.LayoutParams(0, MATCH, 1f))
        return box
    }

    private fun flow() = FlowLayout(this, dp(8f), dp(8f))

    private fun setChip(v: TextView, on: Boolean) {
        v.setTextColor(if (on) pal.chipActiveText else pal.text)
        v.background = if (on) rounded(pal.chipActive, dpf(100f))
        else GlassUi.strokeDrawable(this, pal.chipBg, pal.fieldBorder, 100f, 1f)
    }

    private fun chip(text: String, active: Boolean, onClick: () -> Unit): TextView {
        val v = TextView(this)
        v.text = text
        v.gravity = Gravity.CENTER
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        v.setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
        setChip(v, active)
        v.setOnClickListener { onClick() }
        return v
    }

    private fun field(
        hint: String,
        value: String,
        multi: Boolean,
        mono: Boolean = false,
        password: Boolean = false,
        onChange: (String) -> Unit
    ): EditText {
        val e = EditText(this)
        e.setText(value)
        e.hint = hint
        e.setTextColor(FG)
        e.setHintTextColor(DIM)
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        e.background = GlassUi.strokeDrawable(this, pal.field, pal.fieldBorder, 14f, 1f)
        e.setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        if (mono) e.typeface = Typeface.MONOSPACE
        e.inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        if (multi) e.minLines = 3 else e.setSingleLine(true)
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = onChange(s.toString())
        })
        return e
    }

    // ------------------------------------------------------------------ onCreate

    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs.get(this)
        LocalLlm.init(this)
        cur = prefs.theme()
        bgBmp = loadBg()

        root = FrameLayout(this)
        root.background = GlassUi.backdrop(pal, bgBmp)
        val main = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // верхняя строка: назад + логотип + название
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(4f), dp(16f), dp(4f))
        }
        topBack = object : View(this) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                p.color = FG
                Icons.draw(c, "left", width / 2f, height / 2f, height * 0.64f, p)
            }
        }
        topBack.setOnClickListener { goHome() }
        topBar.addView(topBack, LinearLayout.LayoutParams(dp(46f), dp(46f)))
        topLogo = LogoView(this, false, pal)
        topBar.addView(topLogo, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8f) })
        topTitle = TextView(this).apply {
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
        }
        topBar.addView(topTitle, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(10f) })
        main.addView(topBar, LinearLayout.LayoutParams(MATCH, dp(56f)))

        // прокручиваемая область
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), 0, dp(14f), dp(130f))
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        main.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(main, FrameLayout.LayoutParams(MATCH, MATCH))

        // нижняя кнопка онбординга
        welcomeBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(pal.onAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            background = GlassUi.accent(this@SettingsActivity, pal, 26f)
            elevation = dpf(6f)
            setOnClickListener { welcomeAction?.invoke() }
            visibility = View.GONE
        }
        root.addView(welcomeBtn, FrameLayout.LayoutParams(MATCH, dp(56f)).apply {
            gravity = Gravity.BOTTOM
            setMargins(dp(14f), 0, dp(14f), dp(18f))
        })

        // нижняя панель: поиск + круглая кнопка клавиатуры
        bottomBar = FrameLayout(this)
        val brow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), dp(14f))
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.pill(this@SettingsActivity, pal)
            setPadding(dp(16f), 0, dp(10f), 0)
            elevation = dpf(if (pal.isLight) 4f else 2f)
        }
        searchPill = pill
        pill.addView(IconView(this@SettingsActivity, "search", DIM, 20f), LinearLayout.LayoutParams(dp(20f), dp(20f)))
        searchBox = EditText(this).apply {
            hint = "Поиск настроек"
            setHintTextColor(DIM)
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            setSingleLine(true)
            setPadding(dp(10f), 0, 0, 0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (suppressSearch) return
                    val q = s.toString().trim()
                    if (q.isEmpty()) {
                        if (page == "search") showPage(lastPage)
                    } else {
                        if (page != "search") lastPage = page
                        showSearch(q)
                    }
                }
            })
        }
        pill.addView(searchBox, LinearLayout.LayoutParams(0, dp(50f), 1f))
        brow.addView(pill, LinearLayout.LayoutParams(0, dp(50f), 1f))
        val fab = FabView(this).also { fabView = it }
        fab.setOnClickListener { openTestField() }
        pressable(fab, 0.92f)
        brow.addView(fab, LinearLayout.LayoutParams(dp(56f), dp(56f)).apply { leftMargin = dp(12f) })
        bottomBar.addView(brow, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        root.addView(bottomBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        // полноэкранное пробное поле (кнопка-клавиатура внизу справа), без плашки и заголовка
        testOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.backdrop(pal, null)
            visibility = View.GONE
        }
        val tbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(4f), dp(16f), dp(4f))
        }
        val tback = object : View(this) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                p.color = FG
                Icons.draw(c, "left", width / 2f, height / 2f, height * 0.64f, p)
            }
        }
        tback.setOnClickListener { closeTestField() }
        tbar.addView(tback, LinearLayout.LayoutParams(dp(46f), dp(46f)))
        tbar.addView(tv("Проверка клавиатуры", 17f, DIM), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(6f) })
        testOverlay.addView(tbar, LinearLayout.LayoutParams(MATCH, dp(56f)))
        testBox = EditText(this).apply {
            hint = "Печатайте здесь…"
            setHintTextColor(FAINT)
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            background = null
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        testOverlay.addView(testBox, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(testOverlay, FrameLayout.LayoutParams(MATCH, MATCH))

        root.setOnApplyWindowInsetsListener { v, ins ->
            var bt = ins.systemWindowInsetBottom
            if (Build.VERSION.SDK_INT >= 30) bt = max(bt, ins.getInsets(WindowInsets.Type.ime()).bottom)
            v.setPadding(0, ins.systemWindowInsetTop, 0, bt)
            ins
        }
        setContentView(root)

        val lastCrash = takeCrash()
        if (lastCrash != null) {
            AlertDialog.Builder(this)
                .setTitle("Прошлый запуск завершился ошибкой")
                .setMessage(lastCrash.take(1800))
                .setPositiveButton("Понятно", null)
                .showGlass()
        }
        try {
            if (!prefs.sp.getBoolean("onboarded", false)) showPage("welcome") else showPage("home")
        } catch (t: Throwable) {
            val sw = StringWriter()
            t.printStackTrace(PrintWriter(sw))
            content.addView(tv("Ошибка запуска\n" + t.javaClass.simpleName + ": " + t.message + "\n\n" + sw.toString().take(1600), 12.5f, FG).apply {
                setPadding(dp(14f), dp(20f), dp(14f), dp(20f))
                setLineSpacing(dpf(2f), 1f)
            })
        }
    }

    private fun takeCrash(): String? {
        val f = File(filesDir, "crash.txt")
        if (!f.exists()) return null
        val s = try { f.readText() } catch (e: Throwable) { null }
        f.delete()
        return s
    }

    override fun onResume() {
        super.onResume()
        if (page == "welcome") showPage("welcome")
        else if (page == "log" && ::logHost.isInitialized) fillLog()
    }

    private fun loadBg(): Bitmap? {
        val f = File(filesDir, "bg.jpg")
        return if (f.exists()) try { BitmapFactory.decodeFile(f.path) } catch (e: Throwable) { null } else null
    }

    private fun saveTheme() {
        prefs.themeJson = cur.toJson()
    }

    private fun goHome() {
        prefs.sp.edit().putBoolean("onboarded", true).apply()
        welcomeStep = -1
        if (searchBox.text.isNotEmpty()) {
            suppressSearch = true
            searchBox.setText("")
            suppressSearch = false
        }
        showPage("home")
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::testOverlay.isInitialized && testOverlay.visibility == View.VISIBLE) {
            closeTestField()
        } else if (page == "welcome") {
            if (welcomeStep >= 1) {
                welcomeStep = 0
                showPage("welcome")
            } else {
                goHome()
            }
        } else if (page != "home") {
            goHome()
        } else super.onBackPressed()
    }

    /** Пробное поле: открывается на весь экран (без плашек и диалогов), сразу с клавиатурой. */
    private fun openTestField() {
        stopImeWatch()
        testOverlay.visibility = View.VISIBLE
        testOverlay.alpha = 0f
        testOverlay.animate().alpha(1f).setDuration(180).start()
        testOverlay.translationY = dpf(18f)
        testOverlay.animate().translationY(0f).setDuration(220).setInterpolator(DecelerateInterpolator(1.6f)).start()
        testBox.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        testBox.postDelayed({ imm.showSoftInput(testBox, InputMethodManager.SHOW_IMPLICIT) }, 100)
    }

    private fun closeTestField() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(testBox.windowToken, 0)
        testOverlay.animate().alpha(0f).setDuration(140).withEndAction {
            testOverlay.visibility = View.GONE
            if (page == "welcome") startImeWatch()
            if (page == "log" && ::logHost.isInitialized) fillLog()
        }.start()
    }

    // ------------------------------------------------------------------ роутер

    private val barTitles = mapOf("themes" to "Темы", "about" to "О приложении", "search" to "Поиск")

    /** Любая ошибка отрисовки экрана не валит приложение, а показывается текстом на экране. */
    private fun showPage(id: String) {
        try {
            showPageInner(id)
        } catch (t: Throwable) {
            val sw = StringWriter()
            t.printStackTrace(PrintWriter(sw))
            try {
                content.removeAllViews()
                content.addView(tv("Ошибка экрана «" + id + "»\n" + t.javaClass.simpleName + ": " + t.message + "\n\n" + sw.toString().take(1600), 12.5f, FG).apply {
                    setPadding(dp(14f), dp(20f), dp(14f), dp(20f))
                    setLineSpacing(dpf(2f), 1f)
                })
                animateContentIn()
            } catch (ignored: Throwable) {
            }
        }
    }

    private fun showPageInner(id: String) {
        if (id == "welcome" && welcomeStep < 0) welcomeStep = 0
        page = id
        val home = id == "home"
        val welcome = id == "welcome"
        val barTitle = barTitles[id]
        topBar.visibility = if (welcome) View.GONE else View.VISIBLE
        topBack.visibility = if (home) View.GONE else View.VISIBLE
        topLogo.visibility = if (home) View.VISIBLE else View.GONE
        topTitle.visibility = if (home || barTitle != null) View.VISIBLE else View.GONE
        topTitle.text = if (home) "ZKeys Клавиатура" else barTitle ?: ""
        topTitle.setTextColor(pal.text)
        topTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (home) 23f else 22f)
        bottomBar.visibility = if (id == "about" || welcome) View.GONE else View.VISIBLE
        welcomeBtn.visibility = if (welcome) View.VISIBLE else View.GONE
        root.background = GlassUi.backdrop(pal, bgBmp)
        content.setPadding(dp(16f), 0, dp(16f), dp(132f))
        content.removeAllViews()
        when (id) {
            "home" -> homePage()
            "langs" -> langsPage()
            "themes" -> themesPage()
            "look" -> lookPage()
            "sound" -> soundPage()
            "keys" -> keysPage()
            "text" -> textPage()
            "gestures" -> gesturesPage()
            "topbar" -> topBarPage()
            "personal" -> personalPage()
            "log" -> logPage()
            "about" -> aboutPage()
            "ai" -> aiSection()
            "snow" -> snowPage()
            "font" -> fontPage()
            "custom" -> customPage()
            "welcome" -> welcomePage()
        }
        if (id == "welcome" && welcomeStep >= 1) startImeWatch() else stopImeWatch()
        updateSystemBars()
        if (id != "search") scroll.scrollTo(0, 0)
        animateContentIn()
    }

    // ------------------------------------------------------------------ стиль (Minimal / Liquid / Frosted)

    private fun updateSystemBars() {
        val p = pal
        window.statusBarColor = p.bgTop
        window.navigationBarColor = p.bgBottom
        var flags = window.decorView.systemUiVisibility
        flags = flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        flags = flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        if (p.isLight) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.decorView.systemUiVisibility = flags
    }

    /** Обновляет «раму» при смене стиля: фон, поиск, FAB, кнопку внизу. */
    private fun refreshChrome() {
        val p = pal
        root.background = GlassUi.backdrop(p, bgBmp)
        topTitle.setTextColor(p.text)
        searchPill.background = GlassUi.pill(this, p)
        searchBox.setTextColor(p.text)
        searchBox.setHintTextColor(p.dim)
        welcomeBtn.background = GlassUi.accent(this, p, 26f)
        welcomeBtn.setTextColor(p.onAccent)
        fabView.pal = p
        fabView.invalidate()
        testOverlay.background = GlassUi.backdrop(p, null)
        updateSystemBars()
    }

    /** Выбор стиля интерфейса. По желанию подбирает подходящую тему клавиатуры. */
    /** Сила стекла: меняет и интерфейс (палитра), и параметры стеклянной клавиатуры. */
    private fun applyGlassLevelToTheme(level: Int) {
        cur.put("glass", true)
        cur.put("glassBlur", when (level) { 0 -> 20f; 1 -> 60f; else -> 100f })
        cur.put("glassGloss", when (level) { 0 -> 22f; 1 -> 55f; else -> 88f })
        cur.put("glassRim", when (level) { 0 -> 35f; 1 -> 75f; else -> 100f })
        cur.put("bgDim", when (level) { 0 -> 25f; 1 -> 35f; else -> 55f })
        cur.put("shadow", when (level) { 0 -> 0f; 1 -> 1f; else -> 2f })
        cur.put("pressScale", when (level) { 0 -> 1.03f; 1 -> 1.08f; else -> 1.14f })
        saveTheme()
    }

    private fun selectStyle(style: UiStyle, applyKeyboardTheme: Boolean = true) {
        if (UiStyle.from(prefs.uiStyle) == style && !applyKeyboardTheme) return
        prefs.uiStyle = style.ordinal
        if (applyKeyboardTheme) {
            val preset = Presets.list.firstOrNull { it.first == style.preset }
            if (preset != null) {
                cur = preset.second.copy()
                if (style != UiStyle.MINIMAL) applyGlassLevelToTheme(prefs.glassLevel) else saveTheme()
            }
        }
        refreshChrome()
        showPage(if (page == "search") lastPage else page)
    }

    /** Три плитки выбора стиля — общий элемент для главной и приветствия. */
    private fun styleSwitcherRow(onPicked: ((UiStyle) -> Unit)? = null): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val curStyle = UiStyle.from(prefs.uiStyle)
        for ((i, st) in UiStyle.entries.withIndex()) {
            val tile = StyleTileView(this, st, st == curStyle, pal)
            tile.setOnClickListener {
                if (onPicked != null) onPicked(st) else selectStyle(st, true)
            }
            pressable(tile, 0.96f)
            row.addView(tile, LinearLayout.LayoutParams(0, dp(104f), 1f).apply {
                if (i > 0) leftMargin = dp(8f)
            })
        }
        return row
    }

    // ------------------------------------------------------------------ главная

    private fun homePage() {
        content.addView(tv("ZKEYS · КЛАВИАТУРА", 11.5f, ACC, bold = true).apply {
            letterSpacing = 0.18f
            setPadding(dp(8f), dp(12f), dp(8f), dp(2f))
        })
        content.addView(tv("Стиль интерфейса", 30f, FG, bold = true).apply {
            setPadding(dp(8f), 0, dp(8f), dp(10f))
        })
        content.addView(styleSwitcherRow(), vlp(dp(6f)))
        content.addView(tv(UiStyle.from(prefs.uiStyle).desc, 13f, DIM).apply {
            setPadding(dp(8f), 0, dp(8f), dp(6f))
            setLineSpacing(dpf(2f), 1f)
        }, vlp(dp(4f)))
        content.addView(labelView("ВОЗМОЖНОСТИ"))

        // карусель возможностей
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cards = listOf(
            Triple(0, listOf("Плавающий", "режим"), "look"),
            Triple(1, listOf("Создавайте", "свою тему"), "themes"),
            Triple(2, listOf("Обучение", "быстрому вводу"), "text"),
            Triple(3, listOf("Пишите со", "скоростью звука"), "gestures"),
            Triple(4, listOf("Снег на", "клавиатуре"), "snow")
        )
        for ((i, c) in cards.withIndex()) {
            val fc = FeatureCard(this, c.first, c.second, pal)
            fc.setOnClickListener { showPage(c.third) }
            pressable(fc, 0.95f)
            row.addView(fc, LinearLayout.LayoutParams(dp(152f), dp(124f)).apply {
                rightMargin = dp(10f)
                if (i == 0) leftMargin = dp(2f)
            })
        }
        hs.addView(row)
        content.addView(hs, vlp(dp(10f), dp(6f)))

        // популярные настройки
        val pop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, dpf(20f))
            setPadding(dp(14f), dp(16f), dp(14f), dp(14f))
        }
        pop.addView(tv("Популярные настройки", 20f, FG, bold = true), vlp(dp(12f)))
        class TileDef(val kind: String, val label: String, val get: () -> Boolean, val set: (Boolean) -> Unit)
        val tiles = listOf(
            TileDef("digits", "Дополнительный ряд с цифрами", { prefs.bool("numberRow") }, { prefs.putBool("numberRow", it) }),
            TileDef("editor", "Панель редактора", { prefs.bool("editorBar") }, { prefs.putBool("editorBar", it) }),
            TileDef("hints", "Дополнительные символы - @, #, *", { prefs.bool("hints") }, { prefs.putBool("hints", it) }),
            TileDef("popup", "Превью символов", { prefs.bool("popup") }, { prefs.putBool("popup", it) })
        )
        var gr: LinearLayout? = null
        for ((i, td) in tiles.withIndex()) {
            if (i % 2 == 0) {
                gr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                pop.addView(gr, vlp(dp(10f)))
            }
            val qt = QuickTile(this, td.kind, td.label, td.get(), pal)
            qt.setOnClickListener {
                td.set(!qt.on)
                qt.on = td.get()
                qt.invalidate()
                pop(qt)
            }
            pressable(qt, 0.95f)
            gr!!.addView(qt, LinearLayout.LayoutParams(0, dp(118f), 1f).apply {
                if (i % 2 == 0) rightMargin = dp(5f) else leftMargin = dp(5f)
            })
        }
        addCard(pop, dp(12f))

        // список разделов
        val list = card()
        for ((i, it) in items.withIndex()) {
            list.addView(pageRow(it))
            if (i != items.size - 1) list.addView(divider())
        }
        addCard(list, dp(16f))
    }

    private class Item(val id: String, val title: String, val sub: String, val icon: String)

    private val items = listOf(
        Item("langs", "Язык", "Русский, Латинца", "globe"),
        Item("themes", "Темы", "", "palette"),
        Item("look", "Внешний вид", "Высота, отступы", "grid"),
        Item("sound", "Звук и вибрация", "", "sound"),
        Item("keys", "Клавиши", "Ряд с цифрами, отдельная запятая, дополнительные символы", "textA"),
        Item("text", "Ввод текста", "Автоисправление", "pencil"),
        Item("gestures", "Жесты и голос", "Голосовой ввод, управление жестами, свайп", "hand"),
        Item("topbar", "Верхняя панель", "Подсказки, отображение дополнительных функций", "panels"),
        Item("personal", "Персонализация", "Словарь, блокировка слов", "shield"),
        Item("log", "Журнал ввода", "История набора и удаления, копирование", "clip"),
        Item("about", "О приложении", "", "gear"),
        Item("ai", "ИИ-редактор", "Провайдер, ключ, кнопки правки", "sparkle"),
        Item("snow", "Снег и эффекты", "Снежинки, звёзды, мерцание", "snow"),
        Item("font", "Шрифт и размер букв", "Шрифт, толщина, свой файл", "keyboard")
    )

    private fun pageRow(item: Item): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(13f), 0, dp(13f))
        }
        r.addView(IconBox(this, item.icon, ICON_BG, ICON_FG, 11f), LinearLayout.LayoutParams(dp(42f), dp(42f)))
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(tv(item.title, 18.5f))
        if (item.sub.isNotEmpty()) {
            tx.addView(tv(item.sub, 13f, DIM).apply {
                setPadding(0, dp(3f), 0, 0)
                setLineSpacing(dpf(2f), 1f)
            })
        }
        r.addView(tx, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(16f) })
        r.setOnClickListener { showPage(item.id) }
        return pressable(r, 0.98f)
    }

    // ------------------------------------------------------------------ языки

    private fun nativeName(id: String) = when (id) {
        "ru", "ru_abc" -> "Русский"
        "en", "en_abc" -> "English"
        "uk" -> "Українська"
        "de" -> "Deutsch"
        "fr" -> "Français"
        "es" -> "Español"
        "tr" -> "Türkçe"
        "colemak" -> "Colemak"
        "custom" -> "Своя"
        else -> id
    }

    private fun langSub(id: String, cyr: Boolean) = when {
        id == "ru" -> "Стандартная"
        id == "custom" -> "Своя раскладка"
        cyr -> "ЙЦУКЕН"
        else -> "QWERTY"
    }

    private fun langsPage() {
        bigTitle("Языки")
        val host = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(pillField("Поиск языков") { q ->
            langQuery = q
            host.removeAllViews()
            fillLangs(host)
        }, vlp(dp(6f)))
        content.addView(host)
        fillLangs(host)
    }

    private fun fillLangs(host: LinearLayout) {
        val q = langQuery.trim().lowercase()
        val defs = Layouts.allDefs(prefs.customLayout)
        val sel = prefs.langs.toMutableList()
        host.addView(labelView("ДОБАВЛЕННЫЕ"))
        val added = card()
        val addedDefs = sel.mapNotNull { id -> defs.firstOrNull { it.id == id } }
        for ((i, d) in addedDefs.withIndex()) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12f), 0, dp(12f))
            }
            r.addView(IconView(this, "dots", FAINT, 22f), LinearLayout.LayoutParams(dp(22f), dp(26f)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv(d.title, 18.5f))
            col.addView(tv(langSub(d.id, d.cyr), 13f, DIM).apply { setPadding(0, dp(3f), 0, 0) })
            r.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14f) })
            val pen = IconView(this, "pencil", FG, 20f)
            pen.setOnClickListener { showPage("custom") }
            r.addView(pen, LinearLayout.LayoutParams(dp(40f), dp(40f)))
            val del = IconView(this, "trash", FG, 20f)
            del.setOnClickListener {
                if (sel.size <= 1) {
                    toast("Должен остаться хотя бы один язык")
                } else {
                    sel.remove(d.id)
                    prefs.langs = sel
                    showPage("langs")
                }
            }
            r.addView(del, LinearLayout.LayoutParams(dp(40f), dp(40f)))
            added.addView(r)
            if (i != addedDefs.size - 1) added.addView(divider())
        }
        host.addView(added, vlp(dp(10f)))

        host.addView(labelView("ВСЕ"))
        val all = card()
        val rest = defs.filter { it.id !in sel }
            .filter { q.isEmpty() || it.title.lowercase().contains(q) || nativeName(it.id).lowercase().contains(q) }
        for ((i, d) in rest.withIndex()) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(13f), 0, dp(13f))
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            col.addView(tv(d.title, 18.5f))
            col.addView(tv(nativeName(d.id), 17f, FAINT).apply { setPadding(dp(8f), 0, 0, 0) })
            r.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
            val dl = IconView(this, "download", FG, 22f)
            dl.setOnClickListener {
                val l = prefs.langs.toMutableList()
                if (d.id !in l) l.add(d.id)
                prefs.langs = l
                toast("Язык добавлен: ${d.title}")
                showPage("langs")
            }
            r.addView(dl, LinearLayout.LayoutParams(dp(40f), dp(40f)))
            all.addView(r)
            if (i != rest.size - 1) all.addView(divider())
        }
        if (rest.isEmpty()) {
            all.addView(tv("Ничего не найдено", 15f, DIM).apply { setPadding(0, dp(16f), 0, dp(16f)) })
        }
        host.addView(all, vlp(dp(10f)))
    }

    private fun customPage() {
        bigTitle("Своя раскладка")
        val c = card()
        c.addView(
            caption("Строка — ряд, клавиши через пробел. e/é — варианты по долгому нажатию. shift:1.5 — ширина клавиши. Служебные: shift del enter space sym sym1 sym2 abc lang comma period mic emoji tab. Двоеточие и слэш пишутся словами colon и slash."),
            vlp(dp(10f), dp(12f))
        )
        c.addView(field("раскладка", prefs.customLayout, true, mono = true) { prefs.customLayout = it }, vlp(dp(8f)))
        val row = flow()
        row.addView(chip("Взять ЙЦУКЕН", false) {
            prefs.customLayout = Layouts.NUM_ROW + "\n" + Layouts.builtin[0].rows
            showPage("custom")
        })
        row.addView(chip("Сбросить", false) {
            prefs.customLayout = Layouts.CUSTOM_TEMPLATE
            showPage("custom")
        })
        c.addView(row, vlp(dp(8f)))
        addCard(c)
    }

    // ------------------------------------------------------------------ темы

    private fun themesPage() {
        bigTitle("Темы")

        content.addView(labelView("СТИЛЬ ИНТЕРФЕЙСА"))
        content.addView(styleSwitcherRow(), vlp(dp(2f)))
        content.addView(tv(UiStyle.from(prefs.uiStyle).desc, 13f, DIM).apply {
            setPadding(dp(8f), dp(10f), dp(8f), dp(4f))
            setLineSpacing(dpf(2.5f), 1f)
        }, vlp(dp(4f)))

        // основной цвет приложения — любой
        content.addView(labelView("ОСНОВНОЙ ЦВЕТ"))
        val accentCard = card()
        val swatchFlow = flow()
        val defAccent = when (UiStyle.from(prefs.uiStyle)) {
            UiStyle.MINIMAL -> 0xFFFF4D6D.toInt()
            UiStyle.LIQUID -> 0xFFA5B4FF.toInt()
            UiStyle.FROSTED -> 0xFF4F5BD5.toInt()
        }
        val curAccent = if (prefs.uiAccent == 0) defAccent else prefs.uiAccent
        val swatches = listOf(
            0xFFFF4D6D, 0xFFFF7A45, 0xFFF59E0B, 0xFFFACC15, 0xFF34D399,
            0xFF14B8A6, 0xFF22D3EE, 0xFF3B82F6, 0xFF5B6CFF, 0xFF8B5CF6,
            0xFFEC4899, 0xFFA3A3AD
        )
        for (raw in swatches) {
            val col = raw.toInt() or 0xFF000000.toInt()
            val sw = View(this)
            sw.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(col)
                if (col == curAccent) setStroke(dp(2.5f), pal.text)
            }
            sw.setOnClickListener {
                prefs.uiAccent = col
                refreshChrome()
                toast("Основной цвет применён")
                showPage("themes")
            }
            pressable(sw, 0.88f)
            swatchFlow.addView(sw, LinearLayout.LayoutParams(dp(38f), dp(38f)).apply {
                rightMargin = dp(10f)
                bottomMargin = dp(8f)
            })
        }
        val accentChips = flow()
        accentChips.addView(chip("Свой цвет…", false) {
            pickColor(
                if (prefs.uiAccent == 0) pal.accent else prefs.uiAccent,
                { col -> prefs.uiAccent = col; refreshChrome() },
                { showPage("themes") }
            )
        })
        accentChips.addView(chip("Сбросить", false) {
            prefs.uiAccent = 0
            refreshChrome()
            showPage("themes")
        })
        accentCard.addView(swatchFlow, vlp(dp(6f), dp(12f)))
        accentCard.addView(accentChips, vlp(dp(6f), dp(4f)))
        addCard(accentCard, dp(8f))

        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pillBtn(icon: String, text: String, onClick: () -> Unit): View {
            val b = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = GlassUi.pill(this@SettingsActivity, pal)
                setOnClickListener { onClick() }
            }
            b.addView(IconView(this@SettingsActivity, icon, DIM, 19f), LinearLayout.LayoutParams(dp(20f), dp(20f)))
            b.addView(tv(text, 15f, FG).apply { setPadding(dp(8f), 0, 0, 0) })
            pressable(b, 0.96f)
            return b
        }
        content.addView(labelView("СВОЯ ТЕМА"), vlp(0, dp(10f)))
        btns.addView(pillBtn("plus", "Новая тема") { askSaveTheme() }, LinearLayout.LayoutParams(0, dp(50f), 1f).apply { rightMargin = dp(5f) })
        btns.addView(pillBtn("image", "Фото на фон") { pickFile(1, "image/*") }, LinearLayout.LayoutParams(0, dp(50f), 1f).apply { leftMargin = dp(5f) })
        content.addView(btns, vlp(dp(6f), dp(4f)))

        // мои темы
        val ut = prefs.userThemes()
        val mine = ArrayList<Pair<String, Theme>>()
        val keys = ut.keys()
        while (keys.hasNext()) {
            val n = keys.next()
            mine.add(n to Theme.fromJson(ut.optString(n)))
        }
        if (mine.isNotEmpty()) themeSection("МОИ ТЕМЫ", mine, user = true)

        content.addView(labelView("ТЕМЫ КЛАВИАТУРЫ"), vlp(0, dp(6f)))
        themeSection("", presetThemes(
            "Minimal", "Liquid Glass", "Frosted Glass", "Ocean Glass", "Sunset Glass",
            "Янтарь", "Закат", "Океан", "Градиент", "Неон", "Пилюли", "Заливка тёмная", "Liquid Glass светлый"
        ))
        themeSection("ТЁМНЫЕ", presetThemes("Graphite", "Midnight Blue", "Nord", "Dracula", "Coffee", "Cyberpunk", "AMOLED Red", "Neon Green"))
        themeSection("СВЕТЛЫЕ", presetThemes("Sakura", "Mint", "Solarized Light", "Lavender", "Paper"))
        themeSection("СО СНЕГОМ", presetThemes("Зимняя ночь (снег)"))
        themeSection("ЗИМНИЕ", ArrayList())
        themeSection("ПОД ЦВЕТ ОБОЕВ", ArrayList())
        themeSection("СТАНДАРТНЫЕ", presetThemes("Минимал светлая", "AMOLED"))
    }

    private fun presetThemes(vararg names: String): ArrayList<Pair<String, Theme>> {
        val out = ArrayList<Pair<String, Theme>>()
        for (n in names) Presets.list.firstOrNull { it.first == n }?.let { out.add(it.first to it.second) }
        return out
    }

    private fun themeSection(title: String, list: List<Pair<String, Theme>>, user: Boolean = false) {
        if (title.isNotEmpty()) content.addView(labelView(title), vlp())
        if (list.isEmpty()) {
            val c = cardOf(tv("Скоро здесь появятся новые темы", 15f, DIM).apply { setPadding(0, dp(16f), 0, dp(16f)) })
            addCard(c, dp(8f))
            return
        }
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, pair) in list.withIndex()) {
            val name = pair.first
            val t = pair.second
            val selected = if (user) utJson(name) == cur.toJson() else cur.toJson() == t.toJson()
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val fr = FrameLayout(this)
            val cardView = ThemeCardView(this, t, selected, pal)
            fr.addView(cardView, FrameLayout.LayoutParams(dp(110f), dp(78f)))
            if (selected) {
                val pill = TextView(this).apply {
                    text = "изменить"
                    setTextColor(0xFF1C1C22.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
                    background = rounded(0xFFEDEDF2.toInt(), dpf(20f))
                    elevation = dpf(2f)
                }
                fr.addView(pill, FrameLayout.LayoutParams(WRAP, WRAP).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(2f)
                })
                pill.setOnClickListener { showPage("look") }
            }
            wrap.addView(fr, LinearLayout.LayoutParams(dp(110f), dp(96f)))
            wrap.addView(tv(name, 11f, DIM).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(dp(110f), WRAP))
            cardView.setOnClickListener {
                applyThemeByName(name, t)
            }
            if (user) {
                cardView.setOnLongClickListener {
                    AlertDialog.Builder(this)
                        .setTitle("Удалить тему «$name»?")
                        .setPositiveButton("Удалить") { _, _ ->
                            val o = prefs.userThemes()
                            o.remove(name)
                            prefs.saveUserThemes(o)
                            showPage("themes")
                        }
                        .setNegativeButton("Отмена", null)
                        .showGlass()
                    true
                }
            }
            row.addView(wrap, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                rightMargin = dp(10f)
                if (i == 0) leftMargin = dp(2f)
            })
        }
        hs.addView(row)
        content.addView(hs, vlp(dp(8f)))
    }

    private fun utJson(name: String): String = prefs.userThemes().optString(name)

    private fun applyThemeByName(name: String, t: Theme) {
        cur = t.copy()
        saveTheme()
        toast("Тема: $name")
        showPage("themes")
    }

    private fun generateBg() {
        val palettes = listOf(
            0xFF1E3A5F to 0xFF2F5E8C,
            0xFF3A1C4A to 0xFF8A2E6B,
            0xFF0F3B2E to 0xFF1F6B52,
            0xFF3A2A12 to 0xFF8A5A22,
            0xFF14161F to 0xFF2C3350,
            0xFF4A1E1E to 0xFF8C3B2F
        )
        val (a, b) = palettes.random()
        cur.put("bgStart", a)
        cur.put("bgEnd", b)
        cur.put("bgAngle", 135f)
        saveTheme()
        toast("Новый фон сгенерирован")
        showPage("themes")
    }

    private fun askSaveTheme() {
        val e = field("Название темы", "", false) {}
        AlertDialog.Builder(this)
            .setTitle("Новая тема")
            .setView(e)
            .setPositiveButton("Сохранить") { _, _ ->
                val n = e.text.toString().trim().ifEmpty { "Тема ${prefs.userThemes().length() + 1}" }
                val o = prefs.userThemes()
                o.put(n, cur.toJson())
                prefs.saveUserThemes(o)
                showPage("themes")
            }
            .setNegativeButton("Отмена", null)
            .showGlass()
    }

    // ------------------------------------------------------------------ внешний вид

    private fun lookPage() {
        bigTitle("Внешний вид")

        content.addView(labelView("СТИЛЬ"))
        content.addView(styleSwitcherRow(), vlp(dp(2f)))
        content.addView(tv(UiStyle.from(prefs.uiStyle).desc, 13f, DIM).apply {
            setPadding(dp(8f), dp(10f), dp(8f), dp(0f))
            setLineSpacing(dpf(2.5f), 1f)
        }, vlp(dp(2f)))

        content.addView(labelView("ПРЕВЬЮ КЛАВИАТУРЫ"))
        val preview = KeyboardPreviewView(this, cur, prefs, pal)
        content.addView(preview, vlp(dp(8f)))
        val repaint: () -> Unit = { preview.requestLayout(); preview.invalidate() }

        content.addView(labelView("РАЗМЕР"))
        addCard(cardOf(
            inlineSliderRow("heightV", repaint),
            inlineSliderRow("heightH", repaint),
            inlineSliderRow("fontPct", repaint)
        ), dp(8f))

        content.addView(labelView("ПОДБОРОДОК И ОТСТУПЫ"))
        addCard(cardOf(
            themeSliderRow("padBottom", "Высота подбородка", "Пустое место под нижним рядом клавиш: увеличивайте, чтобы кнопки были выше панели смены клавиатуры и навигации", repaint),
            themeSliderRow("padTop", "Отступ над клавишами", "Поле между верхней панелью и первым рядом клавиш", repaint)
        ), dp(8f))

        content.addView(labelView("ОКНО КЛАВИАТУРЫ"))
        addCard(cardOf(
            bToggle("sysInsets", "Системные отступы", "Учитывать навигационную панель Android снизу"),
            bToggle("floatMode", "Плавающий режим", "Клавиатура парит по центру экрана с закруглёнными краями"),
            toggleRow("Режим одной руки", "Расположить клавиши ближе к краю экрана для удобного набора одной рукой", prefs.choice("oneHand") != 0) { on ->
                prefs.putChoice("oneHand", if (on) 1 else 0)
            }
        ), dp(8f))

        content.addView(labelView("СТЕКЛО"))
        val liquidOn = UiStyle.from(prefs.uiStyle) == UiStyle.LIQUID
        val glassCard = card()
        glassCard.addView(toggleRow(
            "Liquid Glass (интерфейс + клавиатура)",
            "Включает жидкое стекло целиком: и оформление приложения, и все клавиши со сферами, бликами, ободами и размытием. Выключение возвращает Minimal",
            liquidOn
        ) { on ->
            selectStyle(if (on) UiStyle.LIQUID else UiStyle.MINIMAL, true)
        })
        glassCard.addView(divider())
        val levelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(14f))
        }
        levelCol.addView(tv("Сила стекла", 18f))
        levelCol.addView(tv("Насколько мощными будут блики, сферы, ободы и размытие", 13f, DIM).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })
        val levelFlow = flow()
        val levelNames = listOf("Слабо", "Сильно", "Очень мощно")
        val curLevel = prefs.glassLevel.coerceIn(0, 2)
        for ((i, nm) in levelNames.withIndex()) {
            val v = chip(nm, curLevel == i) {
                prefs.glassLevel = i
                if (UiStyle.from(prefs.uiStyle) != UiStyle.MINIMAL) applyGlassLevelToTheme(i)
                refreshChrome()
                showPage("look")
            }
            levelFlow.addView(v)
        }
        levelCol.addView(levelFlow)
        glassCard.addView(levelCol)
        addCard(glassCard, dp(8f))
        content.addView(tv("Frosted Glass, готовые темы и свой основной цвет — в разделе «Темы».", 12.5f, FAINT).apply {
            setPadding(dp(8f), dp(2f), dp(8f), dp(8f))
            setLineSpacing(dpf(2f), 1f)
        }, vlp())
    }

    /** Ползунок прямо в карточке (без диалога) — значение применяется сразу. */
    private fun inlineSliderRow(id: String, onChanged: (() -> Unit)? = null): View {
        val p = Schema.byId.getValue(id)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(10f))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(tv(p.label, 18f), LinearLayout.LayoutParams(0, WRAP, 1f))
        val value = tv(fmtNum(p, prefs.num(id)), 14f, ACC, bold = true)
        head.addView(value)
        col.addView(head)
        if (p.desc.isNotEmpty()) {
            col.addView(tv(p.desc, 13f, DIM).apply {
                setPadding(0, dp(3f), 0, 0)
                setLineSpacing(dpf(1.5f), 1f)
            })
        }
        val steps = ((p.max - p.min) / p.step).roundToInt().coerceAtLeast(1)
        val sb = SeekBar(this)
        sb.max = steps
        sb.progress = ((prefs.num(id) - p.min) / p.step).roundToInt().coerceIn(0, steps)
        sb.progressTintList = ColorStateList.valueOf(pal.accent)
        sb.thumbTintList = ColorStateList.valueOf(pal.accent)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, user: Boolean) {
                if (!user) return
                val v = p.min + pr * p.step
                value.text = fmtNum(p, v)
                prefs.putNum(id, v)
                onChanged?.invoke()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        col.addView(sb, vlp(dp(2f)))
        return col
    }

    /** Ползунок свойства темы (например, высота подбородка) прямо в карточке. */
    private fun themeSliderRow(id: String, title: String, desc: String, onChanged: (() -> Unit)? = null): View {
        val p = Schema.byId.getValue(id)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(10f))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(tv(title, 18f), LinearLayout.LayoutParams(0, WRAP, 1f))
        val value = tv(fmtNum(p, cur.num(id)), 14f, ACC, bold = true)
        head.addView(value)
        col.addView(head)
        col.addView(tv(desc, 13f, DIM).apply {
            setPadding(0, dp(3f), 0, 0)
            setLineSpacing(dpf(1.5f), 1f)
        })
        val steps = ((p.max - p.min) / p.step).roundToInt().coerceAtLeast(1)
        val sb = SeekBar(this)
        sb.max = steps
        sb.progress = ((cur.num(id) - p.min) / p.step).roundToInt().coerceIn(0, steps)
        sb.progressTintList = ColorStateList.valueOf(pal.accent)
        sb.thumbTintList = ColorStateList.valueOf(pal.accent)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, user: Boolean) {
                if (!user) return
                val v = p.min + pr * p.step
                value.text = fmtNum(p, v)
                cur.put(id, v)
                saveTheme()
                onChanged?.invoke()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        col.addView(sb, vlp(dp(2f)))
        return col
    }

    // ------------------------------------------------------------------ клавиши

    private fun keysPage() {
        bigTitle("Клавиши")
        addCard(cardOf(
            bToggle("toolbar", "Управление курсором", "Зажмите пробел для управления положением курсора в тексте"),
            bToggle("globeBtn"),
            choiceTapRow("globePos"),
            bToggle("commaKey"),
            choiceTapRow("commaPos"),
            bToggle("numberRow", "Дополнительный ряд с цифрами"),
            bToggle("popup", "Превью символов"),
            bToggle("hints", "Дополнительные символы - @, #, *"),
            bToggle("editorBar")
        ))
    }

    // ------------------------------------------------------------------ верхняя панель

    private fun topBarPage() {
        bigTitle("Верхняя панель")
        addCard(cardOf(
            bToggle("strip", "Панель подсказок"),
            bToggle("suggest", "Подсказки слов"),
            bToggle("emojiHint"),
            bToggle("emailHint"),
            bToggle("contactHint"),
            bToggle("animHints"),
            bToggle("dropHints"),
            bToggle("multiHint"),
            bToggle("hintNav"),
            bToggle("extraBar")
        ))
    }

    // ------------------------------------------------------------------ ввод текста

    private fun textPage() {
        bigTitle("Ввод текста")
        addCard(cardOf(
            bToggle("autoCorrect", "Автоисправление"),
            bToggle("doubleSpace", "Двойной пробел = точка"),
            bToggle("autoCap", "Авто-заглавная"),
            bToggle("instant", "Мгновенный ввод")
        ))
        content.addView(labelView("УМНЫЙ ВВОД"))
        addCard(cardOf(
            bToggle("spatialFix", "Защита от промахов"),
            bToggle("dynamicHitbox", "Динамический хитбокс"),
            bToggle("ngramPredict", "Предсказание следующего слова"),
            bToggle("selfLearn", "Самообучение")
        ))
    }

    // ------------------------------------------------------------------ жесты и голос

    private fun gesturesPage() {
        bigTitle("Жесты и голос")
        addCard(cardOf(
            toggleRow("Голосовой ввод", "Зажимайте пробел и говорите", prefs.choice("spaceHold") == 0) { on ->
                prefs.putChoice("spaceHold", if (on) 0 else 2)
            },
            toggleRow("Голосовой редактор", "Исправляет ошибки, выполняет ваши команды", prefs.bool("voiceAuto")) { v ->
                prefs.putBool("voiceAuto", v)
            }
        ), dp(12f))
        addCard(cardOf(
            toggleRow("Переключение языков по пробелу", null, prefs.choice("spaceSwipe") == 0) { on ->
                prefs.putChoice("spaceSwipe", if (on) 0 else 2)
            },
            toggleRow("Включить swipe-ввод", null, prefs.bool("swipeType")) { v -> prefs.putBool("swipeType", v) },
            toggleRow("Удаление жестами", "Удалять целые слова свайпом от клавиши backspace", prefs.bool("clearAll")) { v ->
                prefs.putBool("clearAll", v)
            }
        ), dp(16f))
        content.addView(labelView("ДОПОЛНИТЕЛЬНО"))
        val rows = ArrayList<View>()
        rows.add(bToggle("swipeTwo"))
        rows.add(sliderRow("swipeThreshold"))
        rows.add(bToggle("swipeSpace"))
        val micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!micOk) {
            rows.add(tapRow("Разрешить доступ к микрофону", "Нужен для голосового ввода") {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5)
            })
        }
        addCard(cardOf(*rows.toTypedArray()))
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (page == "gestures") showPage("gestures")
    }

    // ------------------------------------------------------------------ звук и вибрация

    private fun soundPage() {
        bigTitle("Звук и вибрация")
        addCard(cardOf(
            toggleRow("Виброотклик клавиш", null, prefs.num("hapticMs") > 0f) { on ->
                prefs.putNum("hapticMs", if (on) 10f else 0f)
            },
            bToggle("sound", "Звук клавиш")
        ), dp(12f))
        content.addView(labelView("СИЛА ВИБРАЦИИ"))
        addCard(cardOf(sliderRow("hapticMs", "Длительность вибрации")))
    }

    // ------------------------------------------------------------------ персонализация

    private fun personalPage() {
        bigTitle("Персонализация")
        addCard(cardOf(
            bToggle("selfLearn", "Запоминание ввода (персонализация)"),
            bToggle("profanity")
        ), dp(12f))
        addCard(cardOf(
            tapRow("Редактировать черный список") { editBlacklist() },
            tapRow("Редактировать системный словарь") { showSystemDict() },
            tapRow("Очистить персональный словарь") {
                Dict.get(this).reset()
                toast("Персональный словарь очищен")
            }
        ), dp(12f))
        content.addView(labelView("СЛОВАРЬ"))
        addCard(cardOf(
            tapRow("Импорт слов из файла", "По одному слову в строке") { pickFile(2, "*/*") }
        ))
    }

    private fun editBlacklist() {
        val e = field("Слова через запятую или с новой строки", prefs.sp.getString("blacklist", "") ?: "", true) {}
        AlertDialog.Builder(this)
            .setTitle("Черный список")
            .setView(LinearLayout(this).apply { setPadding(dp(20f), dp(8f), dp(20f), 0); addView(e) })
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.sp.edit().putString("blacklist", e.text.toString()).apply()
                toast("Черный список сохранён")
            }
            .setNegativeButton("Отмена", null)
            .showGlass()
    }

    private fun showSystemDict() {
        val words = Dict.get(this).learnedWords()
        val text = if (words.isEmpty()) "Системный словарь пока пуст." else words.take(300).joinToString(", ")
        infoDialog("Системный словарь", text)
    }

    // ------------------------------------------------------------------ о приложении

    @Suppress("DEPRECATION")
    private fun appVersion(): String {
        return try {
            val pi = packageManager.getPackageInfo(packageName, 0)
            val code: Long = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
            "Версия ${pi.versionName ?: "1.0"} ($code)"
        } catch (e: Throwable) {
            "Версия 1.0"
        }
    }

    private fun aboutPage() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val logoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        logoRow.addView(LogoView(this, true, pal))
        col.addView(View(this), vlp(0, dp(64f)))
        col.addView(logoRow, vlp())
        col.addView(tv("ZKeys Клавиатура", 30f, FG, bold = true).apply { gravity = Gravity.CENTER }, vlp(0, dp(26f)))
        col.addView(View(this), vlp(0, dp(96f)))
        col.addView(tv(appVersion(), 15.5f, FG).apply { gravity = Gravity.CENTER }, vlp(dp(14f)))
        col.addView(cardOf(
            tapRow("Мастер настройки", "Знакомство, выбор стиля и включение клавиатуры") {
                welcomeStep = 0
                showPage("welcome")
            },
            tapRow("Другие приложения ZKeys") { toast("Других приложений пока нет") },
            tapRow("Лицензионное соглашение") {
                infoDialog(
                    "Лицензионное соглашение",
                    "ZKeys — клавиатура для Android. Приложение предоставляется «как есть», без гарантий. " +
                        "Свайп-словари и эмодзи используются локально на устройстве. " +
                        "ИИ-функции работают только с теми провайдерами, которых вы указали сами."
                )
            }
        ), vlp(dp(10f)))
        col.addView(tv("© ZKeys, 2024–2026", 15f, FG).apply { gravity = Gravity.CENTER }, vlp(0, dp(44f)))
        col.addView(tv("Клавиатура для Android", 13f, DIM).apply { gravity = Gravity.CENTER }, vlp(0, dp(4f)))
        content.addView(col)
    }

    // ------------------------------------------------------------------ онбординг

    private fun welcomePage() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val (enabled, sel) = imeState()
        lastImeKey = "$enabled|$sel"
        content.setPadding(dp(20f), 0, dp(20f), dp(170f))
        welcomeBtn.background = GlassUi.accent(this, pal, 26f)
        welcomeBtn.setTextColor(pal.onAccent)
        if (welcomeStep < 0) welcomeStep = 0
        if (welcomeStep >= 1) {
            if (sel) welcomeStep = 3
            welcomeImeSteps(imm, enabled, sel)
        } else {
            welcomeIntro()
        }
    }

    /** Экран знакомства: что умеет клавиатура, выбор стиля и быстрая настройка. */
    private fun welcomeIntro() {
        val p = pal
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12f), 0, dp(4f))
        }
        top.addView(LogoView(this, false, p), LinearLayout.LayoutParams(dp(38f), dp(38f)))
        top.addView(tv("ZKEYS", 13f, ACC, bold = true).apply {
            letterSpacing = 0.22f
            setPadding(dp(10f), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        val skip = tv("Пропустить", 14f, DIM, bold = true).apply {
            setPadding(dp(10f), dp(8f), dp(4f), dp(8f))
            setOnClickListener { goHome() }
        }
        top.addView(pressable(skip, 0.96f))
        content.addView(top, vlp(dp(4f), dp(6f)))

        val emblemRow = FrameLayout(this)
        emblemRow.addView(LogoView(this, true, p), FrameLayout.LayoutParams(dp(96f), dp(96f), Gravity.CENTER))
        content.addView(emblemRow, LinearLayout.LayoutParams(MATCH, dp(112f)).apply { topMargin = dp(8f) })

        content.addView(tv("ДОБРО ПОЖАЛОВАТЬ", 11.5f, ACC, bold = true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.2f
        }, vlp(dp(2f), dp(14f)))
        content.addView(tv("ZKeys — клавиатура,\nкоторую приятно держать", 28f, FG, bold = true).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dpf(3f), 1f)
        }, vlp(dp(8f)))
        content.addView(tv("Открытая клавиатура для Android: свайп-ввод, умные подсказки, ИИ-редактор и стеклянные темы. Без рекламы и слежки — всё остаётся на телефоне.", 14f, DIM).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dpf(3f), 1f)
            setPadding(dp(6f), 0, dp(6f), 0)
        }, vlp(dp(10f)))

        content.addView(labelView("ЧТО УМЕЕТ"), vlp(0, dp(8f)))
        val grid1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        grid1.addView(featureTile("sparkle", "ИИ-редактор", "Исправит, сократит и переведёт"), LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(5f) })
        grid1.addView(featureTile("swipe", "Свайп-ввод", "Слова одним движением пальца"), LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(5f) })
        content.addView(grid1, vlp(dp(8f)))
        val grid2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        grid2.addView(featureTile("keyboard", "Умные подсказки", "Самоучится вашим словам"), LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(5f) })
        grid2.addView(featureTile("palette", "Три стиля", "Minimal, Liquid и Frosted Glass"), LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(5f) })
        content.addView(grid2, vlp(dp(8f)))

        content.addView(labelView("ВЫБЕРИТЕ СТИЛЬ"), vlp(0, dp(10f)))
        content.addView(styleSwitcherRow { st -> selectStyle(st, true) }, vlp(dp(2f)))
        content.addView(tv(UiStyle.from(prefs.uiStyle).desc, 13f, DIM).apply {
            setPadding(dp(8f), dp(10f), dp(8f), 0)
            setLineSpacing(dpf(2.5f), 1f)
        }, vlp(dp(4f)))

        content.addView(labelView("БЫСТРАЯ НАСТРОЙКА"), vlp(0, dp(10f)))
        addCard(cardOf(
            toggleRow("Панель подсказок", "Слова над клавиатурой", prefs.bool("strip")) { prefs.putBool("strip", it) },
            toggleRow("Свайп-ввод", "Проводите пальцем по буквам", prefs.bool("swipeType")) { prefs.putBool("swipeType", it) },
            toggleRow("Ряд цифр", "Цифры над буквами", prefs.bool("numberRow")) { prefs.putBool("numberRow", it) }
        ), dp(8f))

        content.addView(tv("Всё это можно изменить позже в настройках.", 12.5f, FAINT).apply {
            gravity = Gravity.CENTER
        }, vlp(dp(6f)))

        welcomeBtn.text = "Продолжить"
        welcomeAction = {
            welcomeStep = 1
            showPage("welcome")
        }
    }

    private fun featureTile(icon: String, title: String, sub: String): View {
        val p = pal
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.card(this@SettingsActivity, p, 20f)
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
            elevation = dpf(if (p.isLight) 3f else 1.5f)
        }
        c.addView(IconBox(this, icon, p.iconBg, p.iconFg, 13f), LinearLayout.LayoutParams(dp(40f), dp(40f)))
        c.addView(tv(title, 15.5f, p.text, bold = true).apply { setPadding(0, dp(10f), 0, 0) })
        c.addView(tv(sub, 12f, p.dim).apply {
            setPadding(0, dp(3f), 0, 0)
            setLineSpacing(dpf(1.5f), 1f)
        })
        return c
    }

    /** Включение клавиатуры в системе: три шага в стеклянных карточках. */
    private fun welcomeImeSteps(imm: InputMethodManager, enabled: Boolean, sel: Boolean) {
        val p = pal
        val step = if (!enabled) 0 else if (!sel) 1 else 2

        val backRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }
        val back = object : View(this) {
            private val pp = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                pp.color = FG
                Icons.draw(c, "left", width / 2f, height / 2f, height * 0.64f, pp)
            }
        }
        back.setOnClickListener {
            welcomeStep = 0
            showPage("welcome")
        }
        backRow.addView(pressable(back, 0.9f), LinearLayout.LayoutParams(dp(46f), dp(46f)))
        backRow.addView(tv("Шаг ${step + 1} из 3", 14f, DIM), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(4f) })
        content.addView(backRow)

        content.addView(LogoView(this, true, p), LinearLayout.LayoutParams(dp(72f), dp(72f)).apply { topMargin = dp(18f) })
        content.addView(tv("Осталось включить клавиатуру", 28f, FG, bold = true).apply {
            setPadding(0, dp(18f), 0, dp(6f))
        })
        content.addView(tv("ZKeys работает как обычная системная клавиатура: включите её в списке и выберите. Это займёт минуту.", 14f, DIM).apply {
            setLineSpacing(dpf(3f), 1f)
        }, vlp(dp(12f)))

        fun stepCard(num: String, done: Boolean, title: String, sub: String, active: Boolean, onClick: () -> Unit): View {
            val cardView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (active) GlassUi.accent(this@SettingsActivity, p, 24f) else GlassUi.card(this@SettingsActivity, p, 24f)
                setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
                elevation = dpf(3f)
                setOnClickListener { onClick() }
            }
            val badge = TextView(this).apply {
                gravity = Gravity.CENTER
                text = if (done) "✓" else num
                setTextColor(if (active) p.onAccent else if (done) p.accent else p.text)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.DEFAULT_BOLD
                background = StrokeRoundDrawable(
                    if (active) GlassUi.alpha(p.onAccent, 0.18f) else p.iconBg,
                    if (active) GlassUi.alpha(p.onAccent, 0.45f) else p.borderStrong,
                    resources.displayMetrics.density, 100f, 1f
                )
            }
            cardView.addView(badge, LinearLayout.LayoutParams(dp(42f), dp(42f)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv(title, 18f, if (active) p.onAccent else p.text, bold = true))
            col.addView(tv(sub, 13f, if (active) GlassUi.alpha(p.onAccent, 0.82f) else p.dim).apply {
                setPadding(0, dp(3f), 0, 0)
                setLineSpacing(dpf(1.5f), 1f)
            })
            cardView.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14f) })
            return pressable(cardView, 0.98f)
        }

        addCard(stepCard("1", enabled, "Включите ZKeys", "Настройки → Языки и ввод → Экранная клавиатура → Управление клавиатурами → ZKeys", active = !enabled) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }, dp(10f))
        addCard(stepCard("2", sel, "Выберите ZKeys", "Нажмите, чтобы открыть список клавиатур и выбрать ZKeys", active = enabled && !sel) {
            imm.showInputMethodPicker()
        }, dp(10f))
        addCard(stepCard("3", sel, "Готово!", "Клавиатура ZKeys появится, когда вы нажмёте на любое поле ввода", active = sel) {
            goHome()
        }, dp(10f))

        if (!sel) {
            content.addView(tv("Уже выбрали? Продолжить в настройки →", 15f, ACC, bold = true).apply {
                setPadding(dp(8f), dp(20f), 0, 0)
                setOnClickListener { goHome() }
            }, vlp())
        }

        welcomeBtn.text = when (step) {
            0 -> "Открыть настройки клавиатур"
            1 -> "Выбрать клавиатуру"
            else -> "Готово"
        }
        welcomeAction = {
            when (step) {
                0 -> startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                1 -> imm.showInputMethodPicker()
                else -> goHome()
            }
        }
    }

    // ------------------------------------------------------------------ состояние клавиатуры в системе

    /** Включена ли ZKeys в списке клавиатур и выбрана ли она сейчас. */
    private fun imeState(): Pair<Boolean, Boolean> {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        var enabled = false
        try {
            enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        } catch (e: Throwable) {
        }
        if (!enabled) {
            try {
                val sec = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_INPUT_METHODS) ?: ""
                enabled = sec.split(":").any { it.trim().startsWith("$packageName/") }
            } catch (e: Throwable) {
                // Android 14+: ключ закрыт для targetSdk 34+, остаётся enabledInputMethodList
            }
        }
        var selected = false
        try {
            val def = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
            selected = def.startsWith("$packageName/")
        } catch (e: Throwable) {
        }
        if (!selected && enabled) {
            // запасной путь: система уже держит наш сервис — значит клавиатура выбрана
            selected = KeyboardService.alive
        }
        return enabled to (enabled && selected)
    }

    private fun startImeWatch() {
        stopImeWatch()
        val r = object : Runnable {
            override fun run() {
                if (page != "welcome" || welcomeStep < 1) return
                val (en, sel) = imeState()
                val key = "$en|$sel"
                if (key != lastImeKey) {
                    lastImeKey = key
                    showPage("welcome")
                    return
                }
                uiHandler.postDelayed(this, 800)
            }
        }
        imeWatch = r
        uiHandler.postDelayed(r, 800)
    }

    private fun stopImeWatch() {
        imeWatch?.let { uiHandler.removeCallbacks(it) }
        imeWatch = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && page == "welcome") {
            val (en, sel) = imeState()
            val key = "$en|$sel"
            if (key != lastImeKey) {
                lastImeKey = key
                showPage("welcome")
            }
        }
    }

    override fun onDestroy() {
        stopImeWatch()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ журнал ввода (кейлогер по желанию)

    private val timeFmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault())

    private fun logPage() {
        bigTitle("Журнал ввода")
        val logOn = prefs.sp.getBoolean("logOn", false)
        addCard(cardOf(
            toggleRow("Журнал ввода", "Записывает всё, что вы печатаете и стираете. Данные хранятся только на этом устройстве", logOn) { on ->
                prefs.sp.edit().putBoolean("logOn", on).apply()
                if (!on) toast("Журнал выключен, история сохранена")
                fillLog()
            }
        ), dp(12f))

        content.addView(labelView("ХРАНИТЬ ЗАПИСИ"))
        val keepOpts = listOf("1 час", "24 часа", "7 дней", "30 дней", "Всегда")
        val keepCard = card()
        val fl = flow()
        val chips = ArrayList<TextView>()
        val curKeep = prefs.sp.getInt("logKeep", 1)
        for ((i, o) in keepOpts.withIndex()) {
            val v = chip(o, curKeep == i) {
                prefs.sp.edit().putInt("logKeep", i).apply()
                for ((j, cv) in chips.withIndex()) setChip(cv, j == i)
                InputLog.prune(this)
                fillLog()
            }
            chips.add(v)
            fl.addView(v)
        }
        keepCard.addView(fl, vlp(dp(10f), dp(10f)))
        addCard(keepCard, dp(14f))

        content.addView(labelView("ИСТОРИЯ"))
        logHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(logHost)
        fillLog()
    }

    private fun fillLog() {
        logHost.removeAllViews()
        val all = InputLog.list(this)
        if (all.isEmpty()) {
            logHost.addView(cardOf(
                tv("Пока пусто. Включите журнал и начните печатать в любом приложении — здесь появится история.", 14f, DIM).apply {
                    setPadding(0, dp(16f), 0, dp(16f))
                    setLineSpacing(dpf(2f), 1f)
                }
            ))
            return
        }
        // панель действий
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, dp(8f))
        }
        bar.addView(tv("Записей: ${all.size}", 14f, DIM), LinearLayout.LayoutParams(0, WRAP, 1f))
        val refresh = chip("Обновить", false) { fillLog() }
        bar.addView(refresh, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(6f) })
        val rewind = chip("Отмотать", false) {
            val back = InputLog.rewindLast(this)
            if (back.isNotEmpty()) toast("Убрана последняя запись")
            fillLog()
        }
        bar.addView(rewind, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(6f) })
        val copyAll = chip("Копировать", false) {
            val clip = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clip.setPrimaryClip(ClipData.newPlainText("input_log", InputLog.fullText(this)))
            toast("Весь текст скопирован")
        }
        bar.addView(copyAll, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(6f) })
        val clear = chip("Очистить", false) {
            AlertDialog.Builder(this)
                .setTitle("Очистить журнал?")
                .setPositiveButton("Очистить") { _, _ ->
                    InputLog.clear(this)
                    fillLog()
                    toast("Журнал очищен")
                }
                .setNegativeButton("Отмена", null)
                .showGlass()
        }
        bar.addView(clear)
        logHost.addView(pressable(card().apply { addView(bar) }, 0.99f), vlp(dp(8f)))

        // записи: новые сверху, показываем последние 200
        val shown = all.takeLast(200).reversed()
        val c = card()
        for ((n, e) in shown.withIndex()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12f), 0, dp(12f))
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv(timeFmt.format(Date(e.time)) + if (e.kind == 'd') "  ·  удалено" else "  ·  ввод", 11.5f, DIM))
            val text = if (e.kind == 'd') "⌫ ${e.text}" else e.text
            col.addView(tv(text.replace("\n", " ↵ "), 15.5f, if (e.kind == 'd') DIM else FG).apply {
                setPadding(0, dp(3f), 0, 0)
                setLineSpacing(dpf(2f), 1f)
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(10f) })
            val del = IconView(this, "trash", DIM, 20f)
            del.setOnClickListener {
                InputLog.removeAt(this, e.index)
                fillLog()
            }
            row.addView(del, LinearLayout.LayoutParams(dp(38f), dp(38f)))
            row.setOnClickListener {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("input_log", e.text))
                toast("Скопировано: ${e.text.take(24)}")
            }
            pressable(row, 0.985f)
            c.addView(row)
            if (n != shown.size - 1) c.addView(divider())
        }
        logHost.addView(c, vlp(dp(8f)))
        if (all.size > shown.size) {
            logHost.addView(tv("Показаны последние ${shown.size} из ${all.size} записей", 12.5f, FAINT).apply {
                setPadding(dp(8f), dp(2f), 0, dp(10f))
            })
        }
    }

    // ------------------------------------------------------------------ снег / шрифт

    private fun snowPage() {
        bigTitle("Снег и эффекты")
        val c = card()
        themeProps(c, "Снег")
        addCard(c)
    }

    private fun fontPage() {
        bigTitle("Шрифт и размер букв")
        val c = card()
        themeProps(c, "Шрифт")
        c.addView(label("Свой шрифт"), vlp())
        val fl = flow()
        fl.addView(chip("Загрузить .ttf / .otf", false) { pickFile(3, "*/*") })
        fl.addView(chip("Убрать свой шрифт", false) {
            Fonts.customFile(this).delete()
            if (cur.choice("font") == Schema.FONT_CUSTOM) cur.put("font", 0)
            prefs.fontStamp = System.currentTimeMillis()
            saveTheme()
            showPage("font")
        })
        c.addView(fl, vlp(dp(8f)))
        c.addView(caption(if (Fonts.customFile(this).exists()) "Свой шрифт загружен." else "Свой шрифт не загружен."), vlp(dp(10f)))
        addCard(c)
    }

    // ------------------------------------------------------------------ поиск

    private class SEntry(val title: String, val sub: String, val page: String)

    private val searchIndex = listOf(
        SEntry("Языки", "Русский, Латинца, раскладки", "langs"),
        SEntry("Темы", "Оформление, фон, готовые темы", "themes"),
        SEntry("Внешний вид", "Высота клавиатуры, отступы, размер шрифта", "look"),
        SEntry("Звук и вибрация", "Виброотклик, звук клавиш", "sound"),
        SEntry("Клавиши", "Ряд с цифрами, запятая, глобус, дополнительные символы", "keys"),
        SEntry("Ввод текста", "Автоисправление, авто-заглавная, умный ввод", "text"),
        SEntry("Жесты и голос", "Голосовой ввод, свайп-ввод, удаление жестами", "gestures"),
        SEntry("Верхняя панель", "Подсказки, эмодзи, дополнительные возможности", "topbar"),
        SEntry("Персонализация", "Словарь, черный список, блокировка слов", "personal"),
        SEntry("Журнал ввода", "История набора и удаления, копирование, срок хранения", "log"),
        SEntry("О приложении", "Версия, лицензия", "about"),
        SEntry("ИИ-редактор", "Провайдер, ключ, кнопки правки", "ai"),
        SEntry("Снег и эффекты", "Снежинки, звёзды, мерцание", "snow"),
        SEntry("Шрифт и размер букв", "Шрифт, толщина, свой файл", "font"),
        SEntry("Высота клавиатуры", "Внешний вид", "look"),
        SEntry("Системные отступы", "Внешний вид", "look"),
        SEntry("Плавающий режим", "Внешний вид", "look"),
        SEntry("Размер шрифта", "Внешний вид", "look"),
        SEntry("Режим одной руки", "Внешний вид", "look"),
        SEntry("Виброотклик клавиш", "Звук и вибрация", "sound"),
        SEntry("Звук клавиш", "Звук и вибрация", "sound"),
        SEntry("Управление курсором", "Клавиши", "keys"),
        SEntry("Кнопка смены языка (глобус)", "Клавиши", "keys"),
        SEntry("Позиция глобуса", "Клавиши", "keys"),
        SEntry("Запятая на отдельной клавише", "Клавиши", "keys"),
        SEntry("Позиция запятой", "Клавиши", "keys"),
        SEntry("Дополнительный ряд с цифрами", "Клавиши", "keys"),
        SEntry("Превью символов", "Клавиши", "keys"),
        SEntry("Дополнительные символы - @, #, *", "Клавиши", "keys"),
        SEntry("Панель редактора", "Клавиши", "keys"),
        SEntry("Автоисправление", "Ввод текста", "text"),
        SEntry("Двойной пробел = точка", "Ввод текста", "text"),
        SEntry("Авто-заглавная", "Ввод текста", "text"),
        SEntry("Мгновенный ввод", "Ввод текста", "text"),
        SEntry("Защита от промахов", "Ввод текста", "text"),
        SEntry("Динамический хитбокс", "Ввод текста", "text"),
        SEntry("Предсказание следующего слова", "Ввод текста", "text"),
        SEntry("Самообучение", "Ввод текста", "text"),
        SEntry("Голосовой ввод", "Жесты и голос", "gestures"),
        SEntry("Голосовой редактор", "Жесты и голос", "gestures"),
        SEntry("Переключение языков по пробелу", "Жесты и голос", "gestures"),
        SEntry("Включить swipe-ввод", "Жесты и голос", "gestures"),
        SEntry("Удаление жестами", "Жесты и голос", "gestures"),
        SEntry("Панель подсказок", "Верхняя панель", "topbar"),
        SEntry("Подсказки слов", "Верхняя панель", "topbar"),
        SEntry("Подсказки эмодзи", "Верхняя панель", "topbar"),
        SEntry("Подсказывать email-адреса", "Верхняя панель", "topbar"),
        SEntry("Подсказывать контакты", "Верхняя панель", "topbar"),
        SEntry("Анимированные подсказки", "Верхняя панель", "topbar"),
        SEntry("Выпадающие подсказки", "Верхняя панель", "topbar"),
        SEntry("Многоязычные подсказки", "Верхняя панель", "topbar"),
        SEntry("Навигация в панели подсказок", "Верхняя панель", "topbar"),
        SEntry("Дополнительные возможности", "Верхняя панель", "topbar"),
        SEntry("Запоминание ввода", "Персонализация", "personal"),
        SEntry("Блокировка нецензурных слов", "Персонализация", "personal"),
        SEntry("Черный список", "Персонализация", "personal"),
        SEntry("Системный словарь", "Персонализация", "personal"),
        SEntry("Очистить персональный словарь", "Персонализация", "personal"),
        SEntry("Журнал ввода", "Записывает всё, что вы печатаете и стираете", "log"),
        SEntry("Хранить записи журнала", "1 час, 24 часа, 7 дней, 30 дней, всегда", "log"),
        SEntry("Liquid Glass", "Стиль интерфейса и клавиатуры", "look"),
        SEntry("Основной цвет", "Цвет акцента приложения", "themes"),
        SEntry("Файл локальной модели", "Локальная LLM без интернета", "ai"),
        SEntry("Пробное поле", "Проверка клавиатуры", "home")
    )

    private fun showSearch(q: String) {
        page = "search"
        topBack.visibility = View.VISIBLE
        topLogo.visibility = View.GONE
        topTitle.visibility = View.VISIBLE
        topTitle.text = "Поиск"
        topTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        bottomBar.visibility = View.VISIBLE
        content.removeAllViews()
        val low = q.lowercase()
        val hits = searchIndex.filter { it.title.lowercase().contains(low) || it.sub.lowercase().contains(low) }
        if (hits.isEmpty()) {
            bigTitle("Ничего не найдено")
            addCard(cardOf(tv("Попробуйте другое слово: «снег», «свайп», «звук», «темы».", 15f, DIM).apply { setPadding(0, dp(16f), 0, dp(16f)) }))
        } else {
            bigTitle("Найдено")
            val c = card()
            for ((i, h) in hits.withIndex()) {
                c.addView(tapRow(h.title, h.sub) {
                    goHome()
                    showPage(h.page)
                })
                if (i != hits.size - 1) c.addView(divider())
            }
            addCard(c)
        }
    }

    // ------------------------------------------------------------------ ИИ (как было)

    private fun aiSection() {
        // миграция старой ссылки Hugging Face: если файл уже лежит локально — просто привязываем его
        if (prefs.aiProvider == 3 && prefs.aiUrl.startsWith("http")) {
            val nm = LocalLlm.fileName(prefs.aiUrl)
            prefs.aiUrl = if (LocalLlm.isReady("local://$nm")) "local://$nm" else ""
        }
        bigTitle("ИИ-редактор")
        content.addView(labelView("ПРОВАЙДЕР"))
        val c = card()
        val fl = flow()
        for ((i, n) in Prefs.providerNames.withIndex()) {
            fl.addView(chip(n, prefs.aiProvider == i) {
                prefs.aiProvider = i
                if (i != 3) prefs.aiUrl = Prefs.providerUrls[i]
                prefs.aiModel = Prefs.providerModels[i]
                showPage("ai")
            })
        }
        c.addView(fl, vlp(dp(8f), dp(8f)))
        if (prefs.aiProvider == 3) {
            c.addView(label("Локальная модель работает только с файлом на телефоне: никаких ссылок, токенов и загрузок из интернета."), vlp())
            val fileLabel = when {
                prefs.aiUrl.startsWith("local://") -> "Выбран файл: " + prefs.aiUrl.removePrefix("local://")
                else -> "Файл модели ещё не выбран"
            }
            c.addView(label(fileLabel), vlp())
            val st = label(if (LocalLlm.isReady(prefs.aiUrl)) "Файл на месте ✓" else "Файл не выбран")
            c.addView(st, vlp())
            val row = flow()
            row.addView(chip("Выбрать файл", false) { pickFile(4, "*/*") })
            row.addView(chip("Страница на GitHub", false) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Prefs.MODEL_PAGE_URL)))
                } catch (e: Throwable) {
                    toast("Не удалось открыть ссылку")
                }
            })
            row.addView(chip("Убрать файл", false) {
                LocalLlm.delete(prefs.aiUrl)
                prefs.aiUrl = ""
                st.text = "Файл не выбран"
                showPage("ai")
            })
            c.addView(row, vlp(dp(8f)))
            c.addView(caption("Подойдёт любой файл модели (например .task, .bin, .litertlm — без строгой проверки формата). Модели для MediaPipe можно взять на странице релизов ZKeys на GitHub. Файл копируется в память приложения и никуда не отправляется."), vlp(dp(4f)))
            c.addView(View(this), vlp(dp(4f)))
        } else {
            c.addView(label("Base URL"), vlp())
            c.addView(field("https://…", prefs.aiUrl, false) { prefs.aiUrl = it.trim() }, vlp(dp(4f)))
            c.addView(label("API-ключ"), vlp())
            c.addView(field("ключ", prefs.aiKey, false, password = true) { prefs.aiKey = it.trim() }, vlp(dp(4f)))
            c.addView(label("Модель"), vlp())
            c.addView(field("модель", prefs.aiModel, false) { prefs.aiModel = it.trim() }, vlp(dp(4f)))
            c.addView(View(this), vlp(dp(8f)))
        }
        addCard(c)

        val s = card()
        slider(s, Prop("temp", "", "Температура", Kind.NUM, 0.3f, 0f, 1.5f, 0.05f), { prefs.aiTemp }, { prefs.aiTemp = it })
        slider(s, Prop("timeout", "", "Таймаут", Kind.NUM, 30f, 5f, 120f, 1f, unit = "с"),
            { prefs.aiTimeout.toFloat() }, { prefs.aiTimeout = it.roundToInt() })
        s.addView(chip("Проверить соединение", false) {
            toast("Запрос…")
            AiClient.call(AiClient.cfg(prefs), "Reply with one word.", "Say OK") { r, er ->
                toast(if (er != null) "Ошибка: $er" else "Работает: $r")
            }
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(0, dp(10f), 0, dp(10f)) })
        addCard(s)

        content.addView(labelView("КНОПКИ ИИ"))
        val list = prefs.prompts()
        for ((i, pr) in list.withIndex()) {
            val pc = card()
            pc.addView(View(this), vlp(0, dp(10f)))
            pc.addView(field("Название", pr.first, false) {
                list[i] = it to list[i].second
                prefs.savePrompts(list)
            }, vlp(dp(4f)))
            pc.addView(field("Инструкция", pr.second, true) {
                list[i] = list[i].first to it
                prefs.savePrompts(list)
            }, vlp(dp(4f)))
            val row = flow()
            row.addView(chip(if (prefs.aiFix == i) "★ Основная" else "Сделать основной", prefs.aiFix == i) {
                prefs.aiFix = i
                showPage("ai")
            })
            row.addView(chip("Удалить", false) {
                list.removeAt(i)
                prefs.savePrompts(list)
                prefs.aiFix = 0
                showPage("ai")
            })
            pc.addView(row, vlp(dp(8f)))
            addCard(pc)
        }
        val bottom = card()
        bottom.addView(View(this), vlp(0, dp(10f)))
        val bf = flow()
        bf.addView(chip("+ Добавить кнопку", false) {
            list.add("Новая" to "Опиши, что сделать с текстом.")
            prefs.savePrompts(list)
            showPage("ai")
        })
        bf.addView(chip("Стандартные", false) {
            prefs.savePrompts(Prefs.defaultPrompts)
            prefs.aiFix = 0
            showPage("ai")
        })
        bottom.addView(bf, vlp(dp(6f)))
        bottom.addView(caption("Основная кнопка — та, что на пилюле «Исправить» рядом с подсказками."), vlp(dp(10f)))
        addCard(bottom)

        content.addView(labelView("СИСТЕМНЫЙ ПРОМПТ"))
        val sp = card()
        sp.addView(field("системный промпт", prefs.aiSystem, true) { prefs.aiSystem = it }, vlp(dp(12f), dp(12f)))
        addCard(sp)
    }

    // ------------------------------------------------------------------ общие рендеры схемы (диалоги/снег/шрифт)

    private fun slider(c: LinearLayout, p: Prop, get: () -> Float, set: (Float) -> Unit) {
        val steps = ((p.max - p.min) / p.step).roundToInt()
        val value = TextView(this).apply {
            text = fmtNum(p, get())
            setTextColor(DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        val name = TextView(this).apply {
            text = p.label
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        }
        c.addView(name, vlp(0, dp(12f)))
        c.addView(value)
        if (p.desc.isNotEmpty()) c.addView(caption(p.desc), vlp(dp(2f)))
        val sb = SeekBar(this)
        sb.max = steps
        sb.progress = ((get() - p.min) / p.step).roundToInt().coerceIn(0, steps)
        sb.progressTintList = ColorStateList.valueOf(pal.accent)
        sb.thumbTintList = ColorStateList.valueOf(pal.accent)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, user: Boolean) {
                if (!user) return
                val v = p.min + pr * p.step
                value.text = fmtNum(p, v)
                set(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        c.addView(sb, vlp(dp(6f)))
    }

    private fun toggle(c: LinearLayout, p: Prop, value: Boolean, set: (Boolean) -> Unit) {
        c.addView(toggleRow(p.label, p.desc.ifEmpty { null }, value) { v -> set(v) })
    }

    private fun choiceRow(c: LinearLayout, p: Prop, current: Int, set: (Int) -> Unit) {
        c.addView(label(p.label).apply { setTextColor(FG); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f) }, vlp(0, dp(12f)))
        if (p.desc.isNotEmpty()) c.addView(caption(p.desc), vlp(dp(4f)))
        val fl = flow()
        val chips = ArrayList<TextView>()
        for ((i, o) in p.options.withIndex()) {
            val v = chip(o, i == current) {
                set(i)
                for ((j, cv) in chips.withIndex()) setChip(cv, j == i)
            }
            chips.add(v)
            fl.addView(v)
        }
        c.addView(fl, vlp(dp(10f)))
    }

    private fun colorRow(c: LinearLayout, p: Prop) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f), 0, dp(10f))
        }
        val sw = View(this)
        val lab = TextView(this).apply {
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        fun paint() {
            sw.background = rounded(cur.color(p.id), dpf(8f)).apply { setStroke(dp(1f), 0x33FFFFFF) }
            lab.text = p.label + "   " + String.format("#%08X", cur.color(p.id))
        }
        paint()
        r.addView(sw, LinearLayout.LayoutParams(dp(36f), dp(24f)))
        r.addView(lab, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(12f) })
        r.setOnClickListener {
            pickColor(cur.color(p.id), onLive = { col ->
                cur.put(p.id, col)
                saveTheme()
                paint()
            })
        }
        c.addView(r, vlp())
    }

    private fun pickColor(initial: Int, onLive: (Int) -> Unit, onDone: (() -> Unit)? = null) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initial, hsv)
        var alpha = Color.alpha(initial)
        var guard = false
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), 0)
        }
        val hex = EditText(this).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        fun color() = Color.HSVToColor(alpha, hsv)
        fun sync() {
            guard = true
            hex.setText(String.format("#%08X", color()))
            guard = false
            onLive(color())
        }
        fun bar(name: String, maxV: Int, v: Int, f: (Int) -> Unit) {
            box.addView(TextView(this).apply { text = name })
            val s = SeekBar(this)
            s.max = maxV
            s.progress = v
            s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, user: Boolean) {
                    if (user) {
                        f(p)
                        sync()
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            box.addView(s)
        }
        bar("Прозрачность", 255, alpha) { alpha = it }
        bar("Оттенок", 359, hsv[0].toInt()) { hsv[0] = it.toFloat() }
        bar("Насыщенность", 100, (hsv[1] * 100).toInt()) { hsv[1] = it / 100f }
        bar("Яркость", 100, (hsv[2] * 100).toInt()) { hsv[2] = it / 100f }
        hex.setText(String.format("#%08X", initial))
        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (guard) return
                try {
                    val c = Color.parseColor(s.toString().trim())
                    alpha = Color.alpha(c)
                    Color.colorToHSV(c, hsv)
                    onLive(c)
                } catch (e: Exception) {
                }
            }
        })
        box.addView(hex)
        AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton("Готово") { _, _ -> onDone?.invoke() }
            .setNegativeButton("Отмена") { _, _ ->
                onLive(initial)
                onDone?.invoke()
            }
            .showGlass()
    }

    private fun renderProps(
        c: LinearLayout,
        props: List<Prop>,
        num: (String) -> Float,
        bool: (String) -> Boolean,
        choice: (String) -> Int,
        set: (String, Any) -> Unit,
        after: () -> Unit
    ) {
        for (p in props) {
            when (p.kind) {
                Kind.NUM -> slider(c, p, { num(p.id) }, { v -> set(p.id, v); after() })
                Kind.BOOL -> toggle(c, p, bool(p.id)) { v -> set(p.id, v); after() }
                Kind.CHOICE -> choiceRow(c, p, choice(p.id)) { i -> set(p.id, i); after() }
                else -> {}
            }
        }
    }

    private fun themeProps(c: LinearLayout, g: String) {
        val props = Schema.theme.filter { it.group == g }
        renderProps(
            c, props.filter { it.kind != Kind.COLOR },
            { cur.num(it) }, { cur.bool(it) }, { cur.choice(it) },
            { id, v -> cur.put(id, v) }, { saveTheme() }
        )
        for (p in props) if (p.kind == Kind.COLOR) colorRow(c, p)
        c.addView(View(this), vlp(dp(8f)))
    }

    // ------------------------------------------------------------------ файлы

    @Suppress("DEPRECATION")
    private fun pickFile(code: Int, mime: String) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = mime
        startActivityForResult(i, code)
    }

    private fun importModel(uri: android.net.Uri) {
        var name = "model.task"
        try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0) ?: name
            }
        } catch (e: Throwable) {}
        name = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "model.bin" }
        toast("Копирую файл модели…")
        Thread {
            val err = try {
                val dir = File(filesDir, "models").apply { mkdirs() }
                val f = File(dir, name)
                contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                    ?: throw RuntimeException("Не удалось открыть файл")
                if (f.length() == 0L) { f.delete(); throw RuntimeException("Файл пустой") }
                null
            } catch (e: Throwable) {
                e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                if (err != null) toast("Ошибка: $err")
                else {
                    prefs.aiUrl = "local://$name"
                    toast("Файл модели выбран: $name")
                    showPage("ai")
                }
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data ?: return
        if (res != RESULT_OK) return
        if (req == 4) { importModel(uri); return }
        try {
            if (req == 1) {
                val o = BitmapFactory.Options()
                o.inJustDecodeBounds = true
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1
                while (o.outWidth / s > 1600) s *= 2
                val o2 = BitmapFactory.Options()
                o2.inSampleSize = s
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return
                File(filesDir, "bg.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                prefs.bgStamp = System.currentTimeMillis()
                bgBmp = bmp
                toast("Фото на фон установлено")
                showPage("themes")
            } else if (req == 2) {
                val t = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
                toast("Добавлено слов: " + Dict.get(this).importText(t))
            } else if (req == 3) {
                val f = Fonts.customFile(this)
                contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                try {
                    Typeface.createFromFile(f)
                } catch (e: Throwable) {
                    f.delete()
                    toast("Не удалось прочитать шрифт")
                    return
                }
                cur.put("font", Schema.FONT_CUSTOM)
                prefs.fontStamp = System.currentTimeMillis()
                saveTheme()
                showPage("font")
            }
        } catch (e: Exception) {
            toast("Ошибка: ${e.message}")
        }
    }

    // ------------------------------------------------------------------ свои View

    private class IconView(ctx: Context, val icon: String, val color: Int, val sizeDp: Float) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            p.color = color
            Icons.draw(c, icon, width / 2f, height / 2f, width * 0.72f, p, icon == "sparkle")
        }
    }

    private class IconBox(ctx: Context, val icon: String, val bg: Int, val fg: Int, val radDp: Float) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val d = ctx.resources.displayMetrics.density
        override fun onDraw(c: Canvas) {
            p.style = Paint.Style.FILL
            p.color = bg
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawRoundRect(r, radDp * d, radDp * d, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f * d
            p.color = combine(fg, Color.WHITE, 0.25f, 0.30f)
            c.drawRoundRect(r, radDp * d, radDp * d, p)
            p.style = Paint.Style.FILL
            p.color = fg
            Icons.draw(c, icon, width / 2f, height / 2f, width * 0.52f, p, icon == "sparkle")
        }

        private fun combine(fgColor: Int, white: Int, fa: Float, wa: Float): Int = Color.argb(
            (fa * 255).toInt(),
            Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor)
        )
    }

    /** Логотип ZKeys: стеклянная клавиша с буквой Z (совпадает с иконкой приложения). */
    private class LogoView(ctx: Context, val big: Boolean, val pal: UiPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val d = ctx.resources.displayMetrics.density
        private val r = RectF()
        override fun onMeasure(w: Int, h: Int) {
            val s = ((if (big) 104f else 32f) * d).toInt()
            setMeasuredDimension(s, s)
        }

        override fun onDraw(c: Canvas) {
            val s = width.toFloat()
            val rad = s * 0.27f
            r.set(0f, 0f, s, s)
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, s, s, pal.accent, pal.accent2, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, p)
            p.shader = LinearGradient(0f, 0f, 0f, s * 0.55f, GlassUi.alpha(Color.WHITE, 0.32f), GlassUi.alpha(Color.WHITE, 0f), Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f * d
            p.color = GlassUi.alpha(Color.WHITE, 0.5f)
            r.set(0.5f * d, 0.5f * d, s - 0.5f * d, s - 0.5f * d)
            c.drawRoundRect(r, rad, rad, p)

            p.style = Paint.Style.FILL
            p.color = pal.onAccent
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.CENTER
            p.textSize = s * (if (big) 0.46f else 0.56f)
            val fm = p.fontMetrics
            val ty = if (big) s * 0.44f else s * 0.5f
            c.drawText("Z", s / 2f, ty - (fm.ascent + fm.descent) / 2f, p)
            p.textAlign = Paint.Align.LEFT
            p.typeface = Typeface.DEFAULT

            if (big) {
                // ряд маленьких «клавиш» под буквой
                p.color = GlassUi.alpha(pal.onAccent, 0.5f)
                val kw = s * 0.13f
                val kh = s * 0.085f
                val gap = s * 0.045f
                val total = 3 * kw + 2 * gap
                val x0 = (s - total) / 2f
                val y0 = s * 0.70f
                for (i in 0 until 3) {
                    c.drawRoundRect(x0 + i * (kw + gap), y0, x0 + i * (kw + gap) + kw, y0 + kh, kh * 0.35f, kh * 0.35f, p)
                }
            }
        }
    }

    /** Плавающая стеклянная кнопка «Проверить клавиатуру». */
    private class FabView(ctx: Context) : View(ctx) {
        var pal: UiPalette = GlassUi.palette(UiStyle.LIQUID)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val rad = w / 2f
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, w, h, pal.accent, pal.accent2, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, rad, p)
            p.shader = LinearGradient(0f, 0f, 0f, h * 0.55f, GlassUi.alpha(Color.WHITE, 0.34f), GlassUi.alpha(Color.WHITE, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, rad, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.2f * resources.displayMetrics.density
            p.color = GlassUi.alpha(Color.WHITE, 0.48f)
            c.drawCircle(cx, cy, rad - 0.6f * resources.displayMetrics.density, p)
            p.style = Paint.Style.FILL
            p.color = pal.onAccent
            Icons.draw(c, "keyboard", cx, cy, w * 0.46f, p)
        }
    }

    /** Переключатель в стиле текущей темы: стеклянная дорожка и светящийся бегунок. */
    private class ToggleView(ctx: Context, val pal: UiPalette, start: Boolean, val onChanged: (Boolean) -> Unit) : View(ctx) {
        var isOn = start
            private set
        private var f = if (start) 1f else 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val d = ctx.resources.displayMetrics.density
        private var anim: ValueAnimator? = null

        fun setChecked(v: Boolean, notify: Boolean = true) {
            if (isOn == v) return
            isOn = v
            anim?.cancel()
            anim = ValueAnimator.ofFloat(f, if (v) 1f else 0f).apply {
                duration = 170
                addUpdateListener {
                    f = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
            if (notify) onChanged(v)
        }

        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((58 * d).toInt(), (36 * d).toInt())

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isPressed = true
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    isPressed = false
                    performClick()
                    setChecked(!isOn)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    isPressed = false
                    return true
                }
            }
            return super.onTouchEvent(e)
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = h / 2f
            val sw = 1.2f * d
            val inset = 1.5f * d

            // дорожка
            p.style = Paint.Style.FILL
            val off = pal.toggleOff
            p.color = blendColors(off, pal.toggleOn, f)
            c.drawRoundRect(inset, inset, w - inset, h - inset, r, r, p)
            if (f > 0.02f) {
                p.shader = LinearGradient(inset, inset, w, h, pal.accent, pal.accent2, Shader.TileMode.CLAMP)
                p.alpha = (f * 255).toInt().coerceIn(0, 255)
                c.drawRoundRect(inset, inset, w - inset, h - inset, r, r, p)
                p.shader = null
                p.alpha = 255
                p.color = GlassUi.alpha(Color.WHITE, 0.28f * f)
                c.drawRoundRect(inset + 2 * d, inset + 1.5f * d, w - inset - 2 * d, h * 0.48f, r, r, p)
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = sw
            p.color = pal.toggleOffLine
            c.drawRoundRect(inset, inset, w - inset, h - inset, r, r, p)
            p.style = Paint.Style.FILL

            // бегунок
            val dOn = h * 0.64f
            val dOff = h * 0.48f
            val diam = dOff + (dOn - dOff) * f
            val cx = h / 2f + (w - h) * f
            p.color = GlassUi.alpha(Color.BLACK, 0.18f)
            c.drawCircle(cx + 0.5f * d, h / 2f + 1.2f * d, diam / 2f, p)
            p.color = blendColors(pal.thumbOff, pal.thumbOn, f)
            c.drawCircle(cx, h / 2f, diam / 2f, p)
            p.color = GlassUi.alpha(Color.WHITE, 0.35f)
            c.drawCircle(cx - diam * 0.12f, h / 2f - diam * 0.14f, diam * 0.26f, p)
        }
    }

    /** Плитка карусели на главной: стеклянная карточка с цветным свечением и иконкой. */
    private class FeatureCard(ctx: Context, val kind: Int, val lines: List<String>, val pal: UiPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val clipPath = Path()
        private val d = ctx.resources.displayMetrics.density

        private fun tint(): Pair<Int, Int> = when (kind) {
            0 -> 0xFF5B8DEF.toInt() to 0xFF7DD3FC.toInt()
            1 -> 0xFFFF4D7A.toInt() to 0xFFFF9AB0.toInt()
            2 -> 0xFFF5B84B.toInt() to 0xFFFFE08A.toInt()
            3 -> 0xFF8B7CFF.toInt() to 0xFFB9A8FF.toInt()
            else -> 0xFF2BB8C4.toInt() to 0xFF7FE3E6.toInt()
        }

        private fun iconName(): String = when (kind) {
            0 -> "onehand"
            1 -> "palette"
            2 -> "textA"
            3 -> "swipe"
            else -> "snow"
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val rad = 22 * d
            val (t1, t2) = tint()
            r.set(0f, 0f, w, h)
            clipPath.reset()
            clipPath.addRoundRect(r, rad, rad, Path.Direction.CW)

            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, 0f, h, pal.cardTop, pal.cardBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, p)
            p.shader = null

            // цветное свечение в углу
            c.save()
            c.clipPath(clipPath)
            p.shader = RadialGradient(w * 0.86f, h * 0.12f, w * 0.85f,
                intArrayOf(GlassUi.alpha(t1, if (pal.isLight) 0.55f else 0.48f), GlassUi.alpha(t2, 0f)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.86f, h * 0.12f, w * 0.85f, p)
            p.shader = null
            c.restore()

            // блик и обод
            p.shader = LinearGradient(0f, 0f, 0f, h * 0.5f, pal.glossTop, pal.glossBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, p)
            p.shader = LinearGradient(0f, 0f, w, h,
                intArrayOf(pal.borderStrong, pal.borderMid, pal.borderSoft),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f * d
            c.drawRoundRect(r, rad, rad, p)

            // иконка в стеклянной плашке
            val b = 40 * d
            val bx = 14 * d
            val by = 14 * d
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(bx, by, bx + b, by + b, t1, t2, Shader.TileMode.CLAMP)
            r.set(bx, by, bx + b, by + b)
            c.drawRoundRect(r, 13 * d, 13 * d, p)
            p.shader = null
            p.color = Color.WHITE
            Icons.draw(c, iconName(), bx + b / 2f, by + b / 2f, b * 0.52f, p)

            // заголовок
            p.style = Paint.Style.FILL
            p.typeface = Typeface.DEFAULT_BOLD
            p.textSize = 15 * d
            p.color = pal.text
            val lineH = 19 * d
            var ty = h - 15 * d - (lines.size - 1) * lineH
            for (line in lines) {
                c.drawText(line, 14 * d, ty, p)
                ty += lineH
            }
            p.typeface = Typeface.DEFAULT
        }
    }

    /** Плитка «популярной настройки»: мини-клавиатура, подпись и кружок-галочка. */
    private class QuickTile(ctx: Context, val kind: String, val label: String, var on: Boolean, val pal: UiPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val d = ctx.resources.displayMetrics.density

        private fun key(c: Canvas, x: Float, y: Float, ww: Float, hh: Float, col: Int, rad: Float) {
            p.style = Paint.Style.FILL
            p.color = col
            r.set(x, y, x + ww, y + hh)
            c.drawRoundRect(r, rad, rad, p)
        }

        private fun line(c: Canvas, x: Float, y: Float, ww: Float, col: Int, th: Float) {
            key(c, x, y, ww, th, col, th / 2f)
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            // фон плитки
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, 0f, h, pal.cardTop, pal.cardBottom, Shader.TileMode.CLAMP)
            r.set(0f, 0f, w, h)
            c.drawRoundRect(r, 18 * d, 18 * d, p)
            p.shader = null
            p.shader = LinearGradient(0f, 0f, 0f, h * 0.5f, pal.glossTop, pal.glossBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, 18 * d, 18 * d, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = if (on) 1.6f * d else 1f * d
            p.color = if (on) pal.accent else pal.borderMid
            r.set(0.8f * d, 0.8f * d, w - 0.8f * d, h - 0.8f * d)
            c.drawRoundRect(r, 18 * d, 18 * d, p)
            p.style = Paint.Style.FILL

            // мини-клавиатура
            val kx = 12 * d
            val kw = w - 24 * d
            val top = 12 * d
            val keyCol = GlassUi.alpha(pal.text, if (pal.isLight) 0.26f else 0.30f)
            val dimCol = GlassUi.alpha(pal.text, 0.16f)
            val hiCol = if (on) pal.accent else GlassUi.alpha(pal.text, 0.45f)
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD

            fun kb(y0: Float, kh: Float, rows: Int) {
                key(c, kx, y0, kw, kh, GlassUi.alpha(pal.text, 0.10f), 6 * d)
                val pad = 4 * d
                val rowH = (kh - pad * (rows + 1)) / rows
                for (rowI in 0 until rows) {
                    val y = y0 + pad + rowI * (rowH + pad)
                    val n = if (rowI % 2 == 0) 5 else 4
                    val gap = 3 * d
                    val kwid = (kw - pad * 2 - gap * (n - 1)) / n
                    for (i in 0 until n) {
                        key(c, kx + pad + i * (kwid + gap), y, kwid, rowH, keyCol, 3 * d)
                    }
                }
            }

            when (kind) {
                "digits" -> {
                    val y = top
                    val n = 6
                    val gap = 3 * d
                    val ww = (kw - gap * (n - 1)) / n
                    p.textSize = 8 * d
                    val fm = p.fontMetrics
                    for (i in 0 until n) {
                        val x = kx + i * (ww + gap)
                        key(c, x, y, ww, 15 * d, if (on) pal.accent else hiCol, 3 * d)
                        p.color = if (on) pal.onAccent else pal.text
                        c.drawText((i + 1).toString(), x + ww / 2f, y + 7.5f * d - (fm.ascent + fm.descent) / 2f, p)
                    }
                    kb(top + 20 * d, 40 * d, 3)
                }
                "editor" -> {
                    val y = top
                    val n = 5
                    val gap = 4 * d
                    val ww = (kw - gap * (n - 1)) / n
                    for (i in 0 until n) {
                        val x = kx + i * (ww + gap)
                        key(c, x, y, ww, 13 * d, dimCol, 3 * d)
                        line(c, x + ww * 0.25f, y + 6.5f * d, ww * 0.5f, pal.accent, 2 * d)
                    }
                    kb(top + 18 * d, 42 * d, 3)
                }
                "hints" -> {
                    kb(top, 30 * d, 2)
                    val y = top + 34 * d
                    val gap = 4 * d
                    val n = 4
                    val ww = (kw - gap * (n - 1)) / n
                    for (i in 0 until n) key(c, kx + i * (ww + gap), y, ww, 16 * d, keyCol, 3 * d)
                    val x = kx + (ww + gap)
                    key(c, x - 2 * d, y - 9 * d, ww + 4 * d, 26 * d, hiCol, 4 * d)
                    p.color = pal.onAccent
                    p.textSize = 11 * d
                    var fm = p.fontMetrics
                    c.drawText("a", x + ww / 2f - 4 * d, y + 6.5f * d - (fm.ascent + fm.descent) / 2f, p)
                    p.textSize = 8 * d
                    fm = p.fontMetrics
                    c.drawText("%", x + ww - 6 * d, y - 2 * d - (fm.ascent + fm.descent) / 2f, p)
                }
                else -> {
                    kb(top, 42 * d, 3)
                    val bx = kx + kw * 0.36f
                    val by = top + 18 * d
                    key(c, bx, by, 26 * d, 26 * d, hiCol, 6 * d)
                    p.color = if (on) pal.onAccent else pal.text
                    p.textSize = 13 * d
                    val fm = p.fontMetrics
                    c.drawText("B", bx + 13 * d, by + 13 * d - (fm.ascent + fm.descent) / 2f, p)
                    p.style = Paint.Style.FILL
                    p.color = GlassUi.alpha(pal.text, 0.7f)
                    c.drawCircle(bx + 26 * d, by + 30 * d, 6 * d, p)
                    key(c, bx + 22 * d, by + 32 * d, 10 * d, 12 * d, GlassUi.alpha(pal.text, 0.7f), 4 * d)
                }
            }

            // подпись (перенос по словам)
            p.typeface = Typeface.DEFAULT
            p.textAlign = Paint.Align.LEFT
            p.textSize = 12.5f * d
            p.color = pal.text
            val maxW = w - 34 * d
            val out = ArrayList<String>()
            var curLine = ""
            for (word in label.split(" ")) {
                val trial = if (curLine.isEmpty()) word else "$curLine $word"
                if (p.measureText(trial) > maxW && curLine.isNotEmpty()) {
                    out.add(curLine)
                    curLine = word
                } else curLine = trial
            }
            if (curLine.isNotEmpty()) out.add(curLine)
            if (out.size > 2) {
                out.removeAt(2)
                while (out.size < 2) out.add("")
            }
            val lh = 15 * d
            var ty = h - 12 * d - (out.size - 1) * lh
            for (lineText in out) {
                c.drawText(lineText, 11 * d, ty, p)
                ty += lh
            }

            // кружок-галочка
            val cx = w - 18 * d
            val cy = 18 * d
            if (on) {
                p.style = Paint.Style.FILL
                p.color = pal.accent
                c.drawCircle(cx, cy, 11 * d, p)
                p.color = pal.onAccent
                Icons.draw(c, "check", cx, cy, 12 * d, p)
            } else {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.5f * d
                p.color = pal.faint
                c.drawCircle(cx, cy, 10.5f * d, p)
            }
            p.style = Paint.Style.FILL
        }
    }

    /** Превью темы: мини-клавиатура в цветах темы. */
    private class ThemeCardView(ctx: Context, val t: Theme, val selected: Boolean, val pal: UiPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val d = ctx.resources.displayMetrics.density

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val c1 = t.color("bgStart")
            val c2 = t.color("bgEnd")
            p.style = Paint.Style.FILL
            if (Color.alpha(c1) > 0) p.color = c1
            r.set(0f, 0f, w, h)
            c.drawRoundRect(r, 14 * d, 14 * d, p)
            if (c2 != c1 && Color.alpha(c2) > 0) {
                p.shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
                c.drawRoundRect(r, 14 * d, 14 * d, p)
                p.shader = null
            }
            // «строки» сверху
            p.color = 0x55FFFFFF
            r.set(10 * d, 9 * d, 26 * d, 12 * d)
            c.drawRoundRect(r, 2 * d, 2 * d, p)
            r.set(30 * d, 9 * d, 52 * d, 12 * d)
            c.drawRoundRect(r, 2 * d, 2 * d, p)

            val kbBg = t.color("keyBg")
            val kb = if (Color.alpha(kbBg) > 8) kbBg else 0x1AFFFFFF
            val act = t.color("actionBg")
            val txt = t.color("keyText")
            val special = 0x22FFFFFF

            val letters = arrayOf("A", "B", "C", "D")
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            p.textSize = 11 * d
            val fm = p.fontMetrics
            val gap = 4 * d
            val kw = (w - 20 * d - gap * 3) / 4
            for (i in 0 until 4) {
                val x = 10 * d + i * (kw + gap)
                val y = 22 * d
                p.style = Paint.Style.FILL
                p.color = if (i == 1) blendColors(kb, 0xFFFFFFFF.toInt(), 0.08f) else kb
                r.set(x, y, x + kw, y + 22 * d)
                c.drawRoundRect(r, 6 * d, 6 * d, p)
                p.color = txt
                c.drawText(letters[i], x + kw / 2f, y + 11 * d - (fm.ascent + fm.descent) / 2f, p)
            }
            val y2 = 49 * d
            p.style = Paint.Style.FILL
            p.color = special
            r.set(10 * d, y2, 26 * d, y2 + 18 * d)
            c.drawRoundRect(r, 6 * d, 6 * d, p)
            p.color = act
            r.set(30 * d, y2, w - 42 * d, y2 + 18 * d)
            c.drawRoundRect(r, 6 * d, 6 * d, p)
            p.color = special
            r.set(w - 38 * d, y2, w - 10 * d, y2 + 18 * d)
            c.drawRoundRect(r, 6 * d, 6 * d, p)

            if (selected) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.4f * d
                p.color = pal.accent
                r.set(1.2f * d, 1.2f * d, w - 1.2f * d, h - 1.2f * d)
                c.drawRoundRect(r, 13 * d, 13 * d, p)
            }
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.LEFT
            p.typeface = Typeface.DEFAULT
        }
    }

    /** Плитка выбора стиля: мини-превью интерфейса в цветах Minimal / Liquid / Frosted. */
    private class StyleTileView(ctx: Context, val style: UiStyle, val selected: Boolean, val outerPal: UiPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val card = RectF()
        private val clipPath = Path()
        private val d = ctx.resources.displayMetrics.density
        private val pp = GlassUi.palette(style)

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val rad = 18 * d
            r.set(0f, 0f, w, h)
            clipPath.reset()
            clipPath.addRoundRect(r, rad, rad, Path.Direction.CW)

            // фон превью
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, 0f, h, pp.bgTop, pp.bgBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, p)
            p.shader = null

            c.save()
            c.clipPath(clipPath)
            // сферы
            p.shader = RadialGradient(w * 0.86f, h * 0.14f, w * 0.8f,
                intArrayOf(GlassUi.alpha(pp.orbA, pp.orbAlpha), GlassUi.alpha(pp.orbA, 0f)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.86f, h * 0.14f, w * 0.8f, p)
            p.shader = RadialGradient(w * 0.1f, h * 0.92f, w * 0.72f,
                intArrayOf(GlassUi.alpha(pp.orbB, pp.orbAlpha * 0.8f), GlassUi.alpha(pp.orbB, 0f)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.1f, h * 0.92f, w * 0.72f, p)
            p.shader = null
            c.restore()

            // мини-карточка настроек
            val cx = 10 * d
            val cy = 12 * d
            val cw = w - 20 * d
            val chh = 40 * d
            card.set(cx, cy, cx + cw, cy + chh)
            p.shader = LinearGradient(cx, cy, cx, cy + chh, pp.cardTop, pp.cardBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(card, 11 * d, 11 * d, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f * d
            p.color = pp.borderStrong
            c.drawRoundRect(card, 11 * d, 11 * d, p)
            // строчки внутри карточки
            p.style = Paint.Style.FILL
            p.color = GlassUi.alpha(pp.accent, 0.9f)
            c.drawCircle(cx + 13 * d, cy + 14 * d, 5 * d, p)
            p.color = GlassUi.alpha(pp.text, 0.85f)
            r.set(cx + 24 * d, cy + 10 * d, cx + cw * 0.72f, cy + 15 * d)
            c.drawRoundRect(r, 2.5f * d, 2.5f * d, p)
            p.color = GlassUi.alpha(pp.dim, 0.7f)
            r.set(cx + 24 * d, cy + 20 * d, cx + cw * 0.55f, cy + 24 * d)
            c.drawRoundRect(r, 2 * d, 2 * d, p)
            // мини-переключатель
            p.color = GlassUi.alpha(pp.accent, 0.9f)
            r.set(cx + cw - 34 * d, cy + 12 * d, cx + cw - 10 * d, cy + 26 * d)
            c.drawRoundRect(r, 7 * d, 7 * d, p)
            p.color = pp.onAccent
            c.drawCircle(cx + cw - 17 * d, cy + 19 * d, 4.5f * d, p)

            // вторая мини-карточка с кнопками
            val cy2 = cy + chh + 7 * d
            card.set(cx, cy2, cx + cw, cy2 + 22 * d)
            p.shader = LinearGradient(cx, cy2, cx, cy2 + 22 * d, pp.cardTop, pp.cardBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(card, 9 * d, 9 * d, p)
            p.shader = null
            p.color = pp.accent
            r.set(cx + 6 * d, cy2 + 7 * d, cx + cw * 0.42f, cy2 + 15 * d)
            c.drawRoundRect(r, 4 * d, 4 * d, p)
            p.color = GlassUi.alpha(pp.text, 0.22f)
            r.set(cx + cw * 0.48f, cy2 + 7 * d, cx + cw - 6 * d, cy2 + 15 * d)
            c.drawRoundRect(r, 4 * d, 4 * d, p)

            // подпись стиля
            p.style = Paint.Style.FILL
            p.typeface = Typeface.DEFAULT_BOLD
            p.textSize = 12.5f * d
            p.textAlign = Paint.Align.CENTER
            p.color = pp.text
            val fm = p.fontMetrics
            c.drawText(style.title, w / 2f, h - 11 * d - (fm.ascent + fm.descent) / 2f, p)
            p.textAlign = Paint.Align.LEFT
            p.typeface = Typeface.DEFAULT

            // обводка выбранного
            if (selected) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.2f * d
                p.color = outerPal.accent
                r.set(1.1f * d, 1.1f * d, w - 1.1f * d, h - 1.1f * d)
                c.drawRoundRect(r, rad - 1.1f * d, rad - 1.1f * d, p)
                // галочка
                p.style = Paint.Style.FILL
                p.color = outerPal.accent
                c.drawCircle(w - 17 * d, 17 * d, 10 * d, p)
                p.color = outerPal.onAccent
                Icons.draw(c, "check", w - 17 * d, 17 * d, 11 * d, p)
            } else {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1f * d
                p.color = outerPal.borderMid
                r.set(0.5f * d, 0.5f * d, w - 0.5f * d, h - 0.5f * d)
                c.drawRoundRect(r, rad, rad, p)
            }
            p.style = Paint.Style.FILL
        }
    }
    /** Живое превью клавиатуры на экране «Внешний вид»: реагирует на размер, стиль и стекло. */
    private class KeyboardPreviewView(ctx: Context, val theme: Theme, val prefs: Prefs, val pal: UiPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val clip = Path()
        private val d = ctx.resources.displayMetrics.density

        override fun onMeasure(w: Int, h: Int) {
            val chin = theme.num("padBottom").coerceIn(0f, 80f) * 0.55f * d
            setMeasuredDimension(MeasureSpec.getSize(w), (212 * d + chin).toInt())
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val float = prefs.bool("floatMode")
            val margin = if (float) w * 0.06f else 0f
            val top = if (float) 6 * d else 0f
            val bottom = h - (if (float) 10 * d else 0f)
            val rad = if (float) 24 * d else 16 * d
            val bg = RectF(margin, top, w - margin, bottom)

            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, top, 0f, bottom, theme.color("bgStart"), theme.color("bgEnd"), Shader.TileMode.CLAMP)
            c.drawRoundRect(bg, rad, rad, p)
            p.shader = null

            clip.reset()
            clip.addRoundRect(bg, rad, rad, Path.Direction.CW)
            c.save()
            c.clipPath(clip)
            if (pal.style != UiStyle.MINIMAL) {
                p.shader = RadialGradient(
                    w * 0.86f, top + (bottom - top) * 0.12f, w * 0.66f,
                    intArrayOf(GlassUi.alpha(pal.orbA, 0.42f), GlassUi.alpha(pal.orbA, 0f)),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                c.drawCircle(w * 0.86f, top + (bottom - top) * 0.12f, w * 0.66f, p)
                p.shader = RadialGradient(
                    w * 0.12f, bottom, w * 0.6f,
                    intArrayOf(GlassUi.alpha(pal.orbB, 0.34f), GlassUi.alpha(pal.orbB, 0f)),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                c.drawCircle(w * 0.12f, bottom, w * 0.6f, p)
                p.shader = null
            }

            val pad = 9 * d
            var y = top + 8 * d
            val hFactor = (prefs.num("heightV") / 100f).coerceIn(0.72f, 1.25f)
            val fFactor = (prefs.num("fontPct") / 100f).coerceIn(0.75f, 1.25f)
            val glass = theme.bool("glass")

            // панель подсказок
            if (prefs.bool("strip")) {
                val stripH = 20 * d
                r.set(bg.left + pad, y, bg.right - pad, y + stripH)
                p.color = GlassUi.alpha(pal.text, if (pal.isLight) 0.10f else 0.08f)
                c.drawRoundRect(r, stripH / 2f, stripH / 2f, p)
                val words = listOf("привет", "как дела", "ок")
                var x = r.left + 10 * d
                p.textAlign = Paint.Align.LEFT
                p.textSize = 10.5f * d * fFactor
                p.typeface = Typeface.DEFAULT_BOLD
                val fm = p.fontMetrics
                for ((i, wd) in words.withIndex()) {
                    p.color = if (i == 1) pal.accent else pal.dim
                    c.drawText(wd, x, r.centerY() - (fm.ascent + fm.descent) / 2f, p)
                    x += p.measureText(wd) + 16 * d
                }
                p.typeface = Typeface.DEFAULT
                y += stripH + 6 * d
            }

            val keyFill = theme.color("keyBg")
            val keyTextCol = theme.color("keyText")
            val spFill = theme.color("specialBg")
            val actFill = theme.color("actionBg")
            val actText = theme.color("actionText")
            val borderC = theme.color("border")

            fun key(x: Float, topY: Float, kw: Float, khh: Float, fill0: Int, text: String?, txtCol: Int = keyTextCol) {
                val rr = minOf(theme.num("radius") * d, khh / 2f)
                val fillCol = if (Color.alpha(fill0) < 12) GlassUi.alpha(pal.text, 0.10f) else fill0
                r.set(x, topY, x + kw, topY + khh)
                p.style = Paint.Style.FILL
                p.color = fillCol
                c.drawRoundRect(r, rr, rr, p)
                if (glass) {
                    p.shader = LinearGradient(
                        0f, topY, 0f, topY + khh,
                        intArrayOf(GlassUi.alpha(Color.WHITE, 0.28f), GlassUi.alpha(Color.WHITE, 0f)),
                        floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                    )
                    c.drawRoundRect(r, rr, rr, p)
                    p.shader = null
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 1f * d
                    p.color = GlassUi.alpha(Color.WHITE, 0.38f)
                    c.drawRoundRect(r, rr, rr, p)
                    p.style = Paint.Style.FILL
                }
                if (Color.alpha(borderC) > 20) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 1f * d
                    p.color = borderC
                    c.drawRoundRect(r, rr, rr, p)
                    p.style = Paint.Style.FILL
                }
                if (text != null) {
                    p.color = txtCol
                    p.textAlign = Paint.Align.CENTER
                    p.textSize = 14f * d * fFactor
                    p.typeface = Typeface.DEFAULT_BOLD
                    val fm = p.fontMetrics
                    c.drawText(text, x + kw / 2f, topY + khh / 2f - (fm.ascent + fm.descent) / 2f, p)
                    p.typeface = Typeface.DEFAULT
                    p.textAlign = Paint.Align.LEFT
                }
            }

            val availW = (bg.right - bg.left) - pad * 2
            val gap = 4 * d
            val rowH = 30 * d * hFactor

            if (prefs.bool("numberRow")) {
                val numH = rowH * 0.7f
                val n = 10
                val kw = (availW - gap * (n - 1)) / n
                for (i in 0 until n) {
                    key(bg.left + pad + i * (kw + gap), y, kw, numH, GlassUi.alpha(pal.text, 0.08f), if (i == 9) "0" else (i + 1).toString(), pal.text)
                }
                y += numH + gap
            }

            val rows = listOf("ЙЦУКЕНГШЩЗ", "ФЫВАПРОЛД", "ЯЧСМИТЬБЮ")
            for ((ri, rowStr) in rows.withIndex()) {
                val n = rowStr.length
                val rowPad = if (ri == 1) 10 * d else 0f
                val usable = availW - rowPad * 2
                val kw = (usable - gap * (n - 1)) / n
                val startX = bg.left + pad + rowPad
                for (i in 0 until n) {
                    key(startX + i * (kw + gap), y, kw, rowH, keyFill, rowStr[i].toString(), keyTextCol)
                }
                y += rowH + gap
            }

            val sideW = availW * 0.24f
            val midW = maxOf(availW - sideW * 2 - gap * 2, 20 * d)
            key(bg.left + pad, y, sideW, rowH, spFill, null)
            key(bg.left + pad + sideW + gap, y, midW, rowH, GlassUi.alpha(pal.text, 0.10f), "Пробел", pal.dim)
            key(bg.right - pad - sideW, y, sideW, rowH, actFill, "➜", actText)

            // подбородок: пустое место под клавишами (как панель смены клавиатуры)
            val chinDp = theme.num("padBottom").coerceIn(0f, 80f)
            if (chinDp > 1f) {
                val markerY = bottom - chinDp * 0.55f * d * 0.5f
                r.set(bg.centerX() - 28 * d, markerY - 2 * d, bg.centerX() + 28 * d, markerY + 2 * d)
                p.color = GlassUi.alpha(pal.text, 0.18f)
                c.drawRoundRect(r, 2 * d, 2 * d, p)
            }
            c.restore()

            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f * d
            p.color = pal.borderMid
            c.drawRoundRect(bg, rad, rad, p)
            p.style = Paint.Style.FILL
        }
    }

}

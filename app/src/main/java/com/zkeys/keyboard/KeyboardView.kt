package com.zkeys.keyboard

import android.content.res.Configuration
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.zkeys.keyboard.spatial.KeyCenter
import com.zkeys.keyboard.spatial.KeyboardModel
import com.zkeys.keyboard.spatial.SpatialKeyCorrection
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Клавиатура, нарисованная вручную на Canvas: никаких вложенных View,
 * ноль аллокаций в onDraw, ввод по касанию вниз, мультитач.
 */
class KeyboardView(ctx: Context) : View(ctx) {

    interface Listener {
        fun onKey(k: Key, alt: String?)
        /** То же, что onKey, но с координатами касания (нужны пространственной коррекции). */
        fun onKeyAt(k: Key, alt: String?, x: Float, y: Float) {
            onKey(k, alt)
        }
        fun onLongKey(k: Key): Boolean
        fun onLangStep(dir: Int)
        fun onCursorSteps(n: Int)
        /** Свайп закончен: ломаная пальца в px. */
        fun onSwipe(xs: FloatArray, ys: FloatArray, n: Int)
        /** Свайп начался после того, как первая буква уже напечаталась по касанию: её надо стереть. */
        fun onRetract()
        fun onClearAll()
    }

    /** Линия одного пальца при свайпе. */
    private class Trail {
        val xs = FloatArray(1500)
        val ys = FloatArray(1500)
        val ts = LongArray(1500)
        var n = 0
        var ended = false
        var endT = 0L
        fun add(x: Float, y: Float, t: Long) {
            if (n >= 1500) return
            if (n > 0 && abs(x - xs[n - 1]) + abs(y - ys[n - 1]) < 1.5f) return
            xs[n] = x; ys[n] = y; ts[n] = t; n++
        }
    }

    private class Ptr(val id: Int) {
        var key: Key? = null
        var downX = 0f
        var downY = 0f
        var sx = 0f
        var sy = 0f
        var swipeOk = false
        var swipe = false
        var trail: Trail? = null
        var clearShown = false
        var clearHover = false
        var clearRun: Runnable? = null
        var lastX = 0f
        var fired = false
        var longDone = false
        var cursor = false
        var cursorAcc = 0f
        var alts: List<String>? = null
        var altSel = 0
        var longRun: Runnable? = null
        var repRun: Runnable? = null
    }

    var listener: Listener? = null

    // ---- внешнее состояние ----
    var theme: Theme = Theme()
        set(v) {
            field = v
            applyTheme()
        }
    var shift = 0
        set(v) {
            if (field != v) {
                field = v
                updateLabels()
                invalidate()
            }
        }
    var langTitle = ""
        set(v) {
            field = v
            updateLabels(); invalidate()
        }
    var abcLabel = "ABC"
        set(v) {
            field = v
            updateLabels(); invalidate()
        }
    var enterLabel: String? = null
        set(v) {
            field = v
            invalidate()
        }
    var extraBottom = 0f
        set(v) {
            if (field != v) {
                field = v
                requestLayout()
            }
        }

    // поведение
    var hapticMs = 10
    var soundOn = false
    var popupOn = true
    var instant = true
    var longPressMs = 280L
    var repeatDelay = 350L
    var repeatRate = 45L
    var spaceArrows2 = true
    var spaceSwipe = 0 // 0 язык, 1 курсор, 2 выкл
    var spaceSwipeDist = 48f
    var cursorStepDp = 14f
    var swipeTypeOn = true
    var swipeEnabled = true // выставляет сервис: только буквенная страница
    var swipeThr = 34f
    var swipeTwo = true
    var clearAllOn = true
    var letterCase = 0
    var showHints = false
    var spatialFix = true
    var dynamicHitbox = true
    /** Самая вероятная следующая буква: её хитбокс динамически расширяется. */
    var expectedNextChar: Char? = null

    private var rows: List<List<Key>> = emptyList()
    private var hasNumRow = false
    private var model: KeyboardModel? = null
    private val ptrs = SparseArray<Ptr>()
    private var previewKey: Key? = null
    private var altPtr: Ptr? = null
    private var altLeft = 0f
    private var altCell = 0f

    private val dens = ctx.resources.displayMetrics.density
    private val sdens = ctx.resources.displayMetrics.scaledDensity
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()

    // кэш размеров (px)
    private var kh = 0f
    private var gapX = 0f
    private var gapY = 0f
    private var side = 0f
    private var pt = 0f
    private var pb = 0f
    private var rad = 0f
    private var borderPx = 0f
    private var shadowPx = 0f
    private var pressScale = 1f
    private var numScale = 0.85f
    private var glass = false
    private var heightScale = 1f
    private var fontScale = 1f

    // кэш цветов
    private var cKeyBg = 0
    private var cKeyBgP = 0
    private var cSpBg = 0
    private var cSpBgP = 0
    private var cActBg = 0
    private var cActBgP = 0
    private var cKeyText = 0
    private var cSpText = 0
    private var cActText = 0
    private var cBorder = 0
    private var cAccent = 0
    private var cPopupBg = 0
    private var cPopupText = 0
    private var cShadow = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glossP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val specP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }
    private val bigP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val iconP = Paint(Paint.ANTI_ALIAS_FLAG)
    private var textOff = 0f
    private var specOff = 0f
    private var bigOff = 0f
    private var iconS = 0f
    private val tmp = RectF()
    private val trails = ArrayList<Trail>()
    private val trailPath = Path()
    private val trailP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var trailShow = true
    private var trailW = 0f
    private var trailTail = 700L
    private var trailGlow = true
    private var trailColor = 0xFF4F5BFF.toInt()
    private val clearR = RectF()
    private val charPos = HashMap<Char, FloatArray>()
    private var unitW = 0f

    private var vibrator: Vibrator? = null
    private var audio: AudioManager? = null

    init {
        isHapticFeedbackEnabled = false
        applyTheme()
    }

    private fun dp(v: Float) = v * dens

    // ------------------------------------------------------------------ данные

    fun setLayout(newRows: List<List<Key>>, numberRow: Boolean) {
        cancelAll()
        rows = newRows
        hasNumRow = numberRow
        relayout()
        requestLayout()
        invalidate()
    }

    private fun applyTheme() {
        val t = theme
        kh = dp(t.num("keyH")) * heightScale
        gapX = dp(t.num("keyGap"))
        gapY = dp(t.num("rowGap"))
        side = dp(t.num("padSide"))
        pt = dp(t.num("padTop"))
        pb = dp(t.num("padBottom"))
        rad = dp(t.num("radius"))
        borderPx = dp(t.num("borderW"))
        shadowPx = dp(t.num("shadow"))
        pressScale = t.num("pressScale")
        numScale = t.num("numRowScale")
        glass = t.bool("glass")
        cKeyBg = t.color("keyBg"); cKeyBgP = t.color("keyBgPressed")
        cSpBg = t.color("specialBg"); cSpBgP = t.color("specialBgPressed")
        cActBg = t.color("actionBg"); cActBgP = t.color("actionBgPressed")
        cKeyText = t.color("keyText"); cSpText = t.color("specialText"); cActText = t.color("actionText")
        cBorder = t.color("border"); cAccent = t.color("accent")
        cPopupBg = t.color("popupBg"); cPopupText = t.color("popupText")
        cShadow = t.color("shadowColor")

        trailShow = t.bool("swipeShow")
        trailW = dp(t.num("swipeW"))
        trailTail = t.num("swipeTail").toLong()
        trailGlow = t.bool("swipeGlow")
        trailColor = t.color("swipeColor")
        letterCase = t.choice("letterCase")
        val tf = Fonts.make(context, t.choice("font"), t.num("fontWeight").toInt(), t.bool("fontItalic"))
        textP.typeface = tf
        specP.typeface = tf
        hintP.typeface = tf
        bigP.typeface = tf
        textP.textSize = t.num("textSize") * fontScale * sdens
        specP.textSize = t.num("specialSize") * fontScale * sdens
        hintP.textSize = t.num("hintSize") * fontScale * sdens
        bigP.textSize = t.num("textSize") * 1.7f * fontScale * sdens
        hintP.color = t.color("hintText")
        strokeP.strokeWidth = max(borderPx, 0.5f)
        rimP.strokeWidth = max(dp(0.9f), 1f)
        textOff = -(textP.fontMetrics.ascent + textP.fontMetrics.descent) / 2f
        specOff = -(specP.fontMetrics.ascent + specP.fontMetrics.descent) / 2f
        bigOff = -(bigP.fontMetrics.ascent + bigP.fontMetrics.descent) / 2f
        iconS = kh * 0.40f
        relayout()
        requestLayout()
        invalidate()
    }

    fun applyBehavior(p: Prefs) {
        hapticMs = p.num("hapticMs").toInt()
        soundOn = p.bool("sound")
        popupOn = p.bool("popup")
        instant = p.bool("instant")
        longPressMs = p.num("longPressMs").toLong()
        repeatDelay = p.num("repeatDelay").toLong()
        repeatRate = p.num("repeatRate").toLong()
        spaceArrows2 = p.bool("spaceArrows2")
        spaceSwipe = p.choice("spaceSwipe")
        spaceSwipeDist = p.num("spaceSwipeDist")
        cursorStepDp = p.num("cursorStep")
        swipeTypeOn = p.bool("swipeType")
        swipeThr = p.num("swipeThreshold")
        swipeTwo = p.bool("swipeTwo")
        clearAllOn = p.bool("clearAll")
        showHints = p.bool("hints")
        spatialFix = p.bool("spatialFix")
        dynamicHitbox = p.bool("dynamicHitbox")
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hp = (if (landscape) p.num("heightH") else p.num("heightV")) / 100f
        heightScale = hp.coerceIn(0.55f, 1.7f)
        fontScale = (p.num("fontPct") / 100f).coerceIn(0.6f, 1.6f)
        applyTheme()
    }

    private fun rowH(i: Int) = if (i == 0 && hasNumRow) kh * numScale else kh

    override fun onMeasure(w: Int, h: Int) {
        var total = pt + pb + extraBottom
        for (i in rows.indices) total += rowH(i)
        if (rows.size > 1) total += gapY * (rows.size - 1)
        setMeasuredDimension(MeasureSpec.getSize(w), total.toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        relayout()
    }

    private fun relayout() {
        val w = width.toFloat()
        if (w <= 0f || rows.isEmpty()) return
        var y = pt
        val gA = Color.argb((theme.num("glassGloss") / 100f * 0.55f * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        val gB = Color.argb((theme.num("glassGloss") / 100f * 0.18f * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        val rA = Color.argb((theme.num("glassRim") / 100f * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        val rB = Color.argb((theme.num("glassRim") / 100f * 0.2f * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        val rC = Color.argb((theme.num("glassRim") / 100f * 0.5f * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        val glossColors = intArrayOf(gA, gB, 0x00FFFFFF)
        val glossPos = floatArrayOf(0f, 0.5f, 1f)
        val rimColors = intArrayOf(rA, rB, rC)
        for (ri in rows.indices) {
            val row = rows[ri]
            val rh = rowH(ri)
            var sum = 0f
            for (k in row) sum += k.weight
            val avail = w - 2 * side - gapX * (row.size - 1)
            var x = side
            for (ci in row.indices) {
                val k = row[ci]
                val kw = avail * k.weight / sum
                k.rect.set(x, y, x + kw, y + rh)
                k.hitL = if (ci == 0) -1e4f else x - gapX / 2
                k.hitR = if (ci == row.size - 1) 1e5f else x + kw + gapX / 2
                k.hitT = if (ri == 0) -1e4f else y - gapY / 2
                k.hitB = if (ri == rows.size - 1) 1e5f else y + rh + gapY / 2
                if (glass && k.type != T_SPACER) {
                    k.gloss = LinearGradient(0f, y, 0f, y + rh, glossColors, glossPos, Shader.TileMode.CLAMP)
                    k.rim = LinearGradient(0f, y, 0f, y + rh, rimColors, glossPos, Shader.TileMode.CLAMP)
                } else {
                    k.gloss = null
                    k.rim = null
                }
                x += kw + gapX
            }
            y += rh + gapY
        }
        charPos.clear()
        var sw = 0f
        var cn = 0
        for (row in rows) for (k in row) {
            if (k.type == T_CHAR && k.text.length == 1 && k.text[0].isLetter()) {
                charPos[k.text[0].lowercaseChar()] = floatArrayOf(k.rect.centerX(), k.rect.centerY())
                sw += k.rect.width(); cn++
            }
        }
        for (row in rows) for (k in row) {
            if (k.type != T_CHAR || k.text.length != 1 || !k.text[0].isLetter()) continue
            for (a in k.alts) if (a.length == 1 && a[0].isLetter()) charPos.putIfAbsent(a[0].lowercaseChar(), charPos[k.text[0].lowercaseChar()]!!)
        }
        unitW = if (cn > 0) sw / cn else 0f
        buildModel()
        updateLabels()
    }

    /** Собирает геометрию букв для пространственной коррекции и движка подсказок. */
    private fun buildModel() {
        val map = LinkedHashMap<Char, KeyCenter>()
        var sumW = 0f
        var cnt = 0
        for (row in rows) {
            for (k in row) {
                if (k.type == T_CHAR && k.text.length == 1 && k.text[0].isLetter()) {
                    val ch = k.text[0].lowercaseChar()
                    map.putIfAbsent(ch, KeyCenter(ch, k.rect.centerX(), k.rect.centerY()))
                    sumW += k.rect.width()
                    cnt++
                }
            }
        }
        // Буквы из долгого нажатия (например, ё/é) сидят в центре своей клавиши.
        for (row in rows) {
            for (k in row) {
                if (k.type != T_CHAR || k.text.length != 1 || !k.text[0].isLetter()) continue
                val c = map[k.text[0].lowercaseChar()] ?: continue
                for (a in k.alts) {
                    if (a.length == 1 && a[0].isLetter()) {
                        val ch = a[0].lowercaseChar()
                        map.putIfAbsent(ch, KeyCenter(ch, c.x, c.y))
                    }
                }
            }
        }
        val pitchX = if (cnt > 0) sumW / cnt + gapX else unitW + gapX
        val pitchY = kh + gapY
        model = KeyboardModel(map.values.toList(), pitchX, pitchY)
    }

    fun letterMap(): Map<Char, FloatArray> = charPos
    fun keyUnit(): Float = unitW
    fun keyboardModel(): KeyboardModel? = model

    /** Буквы рядом с точкой касания и их веса (для движка подсказок). */
    fun neighborLetters(x: Float, y: Float): List<Pair<Char, Float>> {
        val m = model ?: return emptyList()
        return SpatialKeyCorrection.neighborLetters(x, y, rows, m, 5)
    }

    private fun updateLabels() {
        for (row in rows) for (k in row) {
            k.label = when (k.type) {
                T_CHAR -> Layouts.cased(k.text, if (letterCase == 1) 1 else if (letterCase == 2) 0 else shift)
                T_SPACE -> if (spaceArrows2) "‹  $langTitle  ›" else langTitle
                T_SYM -> k.fixed ?: abcLabel
                T_TAB -> k.fixed ?: "Tab"
                else -> ""
            }
        }
    }

    // ------------------------------------------------------------------ рисование

    override fun onDraw(c: Canvas) {
        for (ri in rows.indices) {
            val row = rows[ri]
            for (ci in row.indices) {
                val k = row[ci]
                if (k.type == T_SPACER) continue
                drawKey(c, k)
            }
        }
        val pk = previewKey
        if (pk != null && popupOn && altPtr == null && pk.type == T_CHAR) drawPreview(c, pk)
        val ap = altPtr
        if (ap != null) drawAlts(c, ap)
        for (i in 0 until ptrs.size()) {
            val p = ptrs.valueAt(i)
            if (p.clearShown) drawClear(c, p)
        }
        drawTrails(c)
    }

    private fun drawClear(c: Canvas, p: Ptr) {
        val k = p.key ?: return
        // Минималистичная кнопка «Стереть всё»: только иконка корзины над Backspace.
        val s = dp(44f)
        val r = min(k.rect.right, width - dp(6f))
        clearR.set(r - s, k.rect.top - s - dp(10f), r, k.rect.top - dp(10f))
        fill.color = if (p.clearHover) cAccent else cPopupBg
        val rr = clearR.height() / 2f
        c.drawRoundRect(clearR, rr, rr, fill)
        iconP.color = if (p.clearHover) Color.WHITE else cPopupText
        Icons.draw(c, "trash", clearR.centerX(), clearR.centerY(), s * 0.48f, iconP)
    }

    private fun drawTrails(c: Canvas) {
        if (trails.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        var i = trails.size - 1
        while (i >= 0) {
            val t = trails[i]
            var alpha = 255
            if (t.ended) {
                val fade = (trailTail * 0.5f).coerceIn(150f, 500f)
                val a = 1f - (now - t.endT) / fade
                if (a <= 0f) { trails.removeAt(i); i--; continue }
                alpha = (a * 255f).toInt()
            }
            if (trailShow) drawTrail(c, t, if (t.ended) t.endT else now, alpha)
            i--
        }
        if (trails.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun drawTrail(c: Canvas, t: Trail, ref: Long, alpha: Int) {
        if (t.n < 2) return
        var s = 0
        while (s < t.n - 2 && t.ts[s] < ref - trailTail) s++
        trailPath.rewind()
        trailPath.moveTo(t.xs[s], t.ys[s])
        var j = s + 1
        while (j < t.n - 1) {
            trailPath.quadTo(t.xs[j], t.ys[j], (t.xs[j] + t.xs[j + 1]) / 2f, (t.ys[j] + t.ys[j + 1]) / 2f)
            j++
        }
        trailPath.lineTo(t.xs[t.n - 1], t.ys[t.n - 1])
        val sc = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), alpha)
        if (trailGlow) {
            trailP.color = (trailColor and 0x00FFFFFF) or (0x55 shl 24)
            trailP.strokeWidth = trailW * 2.6f
            c.drawPath(trailPath, trailP)
        }
        trailP.color = trailColor or (0xFF shl 24)
        trailP.strokeWidth = trailW
        c.drawPath(trailPath, trailP)
        c.restoreToCount(sc)
    }

    private fun drawKey(c: Canvas, k: Key) {
        val r = k.rect
        val pr = k.pressed
        val isAct = k.type == T_ENTER
        val isSp = k.type != T_CHAR && k.type != T_SPACE && !isAct
        var bg = if (isAct) (if (pr) cActBgP else cActBg)
        else if (isSp) (if (pr) cSpBgP else cSpBg)
        else (if (pr) cKeyBgP else cKeyBg)
        if (k.type == T_SHIFT && shift == 2) bg = cAccent
        val cx = r.centerX()
        val cy = r.centerY()
        val scaled = pr && pressScale != 1f
        if (scaled) {
            c.save()
            c.scale(pressScale, pressScale, cx, cy)
        }
        val rr = min(rad, min(r.width(), r.height()) / 2f)
        if (shadowPx > 0f && Color.alpha(bg) > 0) {
            fill.color = cShadow
            c.drawRoundRect(r.left, r.top + shadowPx, r.right, r.bottom + shadowPx, rr, rr, fill)
        }
        if (Color.alpha(bg) > 0) {
            fill.color = bg
            c.drawRoundRect(r, rr, rr, fill)
            if (glass && k.gloss != null) {
                glossP.shader = k.gloss
                c.drawRoundRect(r, rr, rr, glossP)
            }
        }
        if (glass && k.rim != null && Color.alpha(bg) > 0) {
            tmp.set(r)
            tmp.inset(rimP.strokeWidth / 2f, rimP.strokeWidth / 2f)
            rimP.shader = k.rim
            c.drawRoundRect(tmp, rr, rr, rimP)
        }
        if (borderPx > 0f) {
            tmp.set(r)
            tmp.inset(borderPx / 2f, borderPx / 2f)
            strokeP.color = cBorder
            c.drawRoundRect(tmp, rr, rr, strokeP)
        }

        val fg = if (isAct) cActText else if (isSp) cSpText else cKeyText
        when (k.type) {
            T_CHAR -> {
                textP.color = fg
                c.drawText(k.label, cx, cy + textOff, textP)
                if (showHints && k.alts.isNotEmpty()) {
                    c.drawText(Layouts.cased(k.alts[0], shift), r.right - dp(5f), r.top + hintP.textSize + dp(2f), hintP)
                }
            }
            T_SPACE -> {
                specP.color = cSpText
                c.drawText(k.label, cx, cy + specOff, specP)
            }
            T_SYM, T_TAB -> {
                specP.color = fg
                c.drawText(k.label, cx, cy + specOff, specP)
            }
            T_SHIFT -> {
                iconP.color = if (shift == 2) Color.WHITE else fg
                Icons.draw(c, "shift", cx, cy, iconS, iconP, shift > 0)
            }
            T_DEL -> {
                iconP.color = fg
                Icons.draw(c, "del", cx, cy, iconS, iconP)
            }
            T_ENTER -> {
                val el = enterLabel
                if (el != null) {
                    specP.color = fg
                    c.drawText(el, cx, cy + specOff, specP)
                } else {
                    iconP.color = fg
                    Icons.draw(c, "enter", cx, cy, iconS, iconP)
                }
            }
            T_LANG -> {
                iconP.color = fg
                Icons.draw(c, "globe", cx, cy, iconS, iconP)
            }
            T_MIC -> {
                iconP.color = fg
                Icons.draw(c, "mic", cx, cy, iconS, iconP)
            }
            T_EMOJI -> {
                iconP.color = fg
                Icons.draw(c, "emoji", cx, cy, iconS, iconP)
            }
        }
        if (scaled) c.restore()
    }

    private fun drawPreview(c: Canvas, k: Key) {
        val w = max(k.rect.width() * 1.3f, dp(50f))
        val h = kh * 1.2f
        var l = k.rect.centerX() - w / 2f
        l = min(max(l, dp(2f)), max(dp(2f), width - w - dp(2f)))
        val t = k.rect.top - h - dp(4f)
        tmp.set(l, t, l + w, t + h)
        val rr = rad + dp(4f)
        fill.color = cPopupBg
        c.drawRoundRect(tmp, rr, rr, fill)
        bigP.color = cPopupText
        c.drawText(k.label, tmp.centerX(), tmp.centerY() + bigOff, bigP)
    }

    private fun drawAlts(c: Canvas, p: Ptr) {
        val k = p.key ?: return
        val a = p.alts ?: return
        val h = kh * 1.1f
        val total = altCell * a.size
        val top = k.rect.top - h - dp(6f)
        tmp.set(altLeft - dp(4f), top - dp(4f), altLeft + total + dp(4f), top + h + dp(4f))
        fill.color = cPopupBg
        c.drawRoundRect(tmp, rad + dp(6f), rad + dp(6f), fill)
        for (i in a.indices) {
            val l = altLeft + i * altCell
            if (i == p.altSel) {
                tmp.set(l + dp(2f), top, l + altCell - dp(2f), top + h)
                fill.color = cAccent
                c.drawRoundRect(tmp, rad, rad, fill)
            }
            bigP.color = if (i == p.altSel) Color.WHITE else cPopupText
            c.drawText(a[i], l + altCell / 2f, top + h / 2f + bigOff, bigP)
        }
    }

    // ------------------------------------------------------------------ касания

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val tr = ptrs.get(id)?.trail
                    if (tr != null) {
                        for (h in 0 until e.historySize) tr.add(e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalEventTime(h))
                    }
                    move(id, e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                up(e.getPointerId(i), e.getX(i), false)
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun findKey(x: Float, y: Float): Key? {
        // Пространственная коррекция: выбираем клавишу по близости к центру,
        // а не только по прямоугольнику. Служебные клавиши не трогаем.
        val m = model
        if (spatialFix && m != null) {
            val k = SpatialKeyCorrection.resolve(
                x, y, rows, m,
                if (dynamicHitbox) expectedNextChar else null,
                dens
            )
            if (k != null) return k
        }
        for (ri in rows.indices) {
            val row = rows[ri]
            for (ci in row.indices) {
                val k = row[ci]
                if (k.type == T_SPACER) continue
                if (x >= k.hitL && x < k.hitR && y >= k.hitT && y < k.hitB) return k
            }
        }
        // запасной поиск: ближайшая клавиша в радиусе 14 dp (увеличенные хитбоксы)
        var best: Key? = null
        var bd = Float.MAX_VALUE
        for (row in rows) for (k in row) {
            if (k.type == T_SPACER) continue
            val dx = maxOf(k.hitL - x, 0f, x - k.hitR)
            val dy = maxOf(k.hitT - y, 0f, y - k.hitB)
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = k }
        }
        val s = dp(14f)
        return if (best != null && bd <= s * s) best else null
    }

    private fun down(id: Int, x: Float, y: Float) {
        val k = findKey(x, y) ?: return
        val p = Ptr(id)
        p.downX = x
        p.downY = y
        p.sx = x
        p.sy = y
        p.lastX = x
        p.swipeOk = swipeTypeOn && swipeEnabled && k.type == T_CHAR && k.text.length == 1 && k.text[0].isLetter()
        ptrs.put(id, p)
        press(p, k)
    }

    private fun press(p: Ptr, k: Key) {
        p.key = k
        p.fired = false
        p.longDone = false
        k.pressed = true
        previewKey = k
        feedback(k)
        val l = listener
        if (k.type == T_DEL) {
            l?.onKeyAt(k, null, p.downX, p.downY)
            p.fired = true
            if (clearAllOn) {
                val cr = Runnable {
                    if (ptrs.get(p.id) === p) {
                        p.clearShown = true
                        performTick()
                        invalidate()
                    }
                }
                p.clearRun = cr
                postDelayed(cr, longPressMs)
            }
            val rr = Runnable {
                val kk = p.key
                if (kk != null && ptrs.get(p.id) === p) {
                    listener?.onKeyAt(kk, null, p.downX, p.downY)
                    postDelayed(p.repRun, repeatRate)
                }
            }
            p.repRun = rr
            postDelayed(rr, repeatDelay)
        } else if (instant && k.type == T_CHAR && k.alts.isEmpty()) {
            l?.onKeyAt(k, null, p.downX, p.downY)
            p.fired = true
        } else if (k.alts.isNotEmpty() || k.type == T_LANG || k.type == T_SPACE) {
            val lr = Runnable { onLong(p) }
            p.longRun = lr
            postDelayed(lr, longPressMs)
        }
        invalidate()
    }

    private fun onLong(p: Ptr) {
        val k = p.key ?: return
        if (ptrs.get(p.id) !== p || p.cursor) return
        if (k.alts.isNotEmpty() && k.type == T_CHAR) {
            val list = ArrayList<String>(k.alts.size)
            for (a in k.alts) list.add(Layouts.cased(a, shift))
            p.alts = list
            altPtr = p
            altCell = max(dp(44f), k.rect.width() * 0.95f)
            val total = altCell * list.size
            altLeft = min(max(k.rect.centerX() - total / 2f, dp(4f)), max(dp(4f), width - total - dp(4f)))
            p.altSel = 0
            performTick()
            invalidate()
        } else if (listener?.onLongKey(k) == true) {
            p.longDone = true
            performTick()
        }
    }

    private fun move(id: Int, x: Float, y: Float) {
        val p = ptrs.get(id) ?: return
        val k = p.key ?: return
        if (p.alts != null) {
            val idx = ((x - altLeft) / altCell).toInt().coerceIn(0, p.alts!!.size - 1)
            if (idx != p.altSel) {
                p.altSel = idx
                invalidate()
            }
            return
        }
        if (p.swipe) {
            p.trail?.add(x, y, SystemClock.uptimeMillis())
            invalidate()
            return
        }
        if (p.clearShown) {
            val hov = x >= clearR.left - dp(14f) && x <= clearR.right + dp(14f) &&
                y <= clearR.bottom + dp(14f) && y >= clearR.top - dp(48f)
            if (hov != p.clearHover) {
                p.clearHover = hov
                if (hov) {
                    removeCallbacks(p.repRun)
                    performTick()
                } else if (p.repRun != null) {
                    postDelayed(p.repRun, repeatRate)
                }
                invalidate()
            }
            return
        }
        if (p.swipeOk && !p.longDone && hypot(x - p.sx, y - p.sy) > dp(swipeThr)) {
            var other = false
            for (i in 0 until ptrs.size()) if (ptrs.valueAt(i).swipe) other = true
            if (swipeTwo || !other) {
                startSwipe(p, x, y)
                return
            }
            p.swipeOk = false
        }
        if (k.type == T_SPACE && spaceSwipe == 0) {
            if (!p.cursor && abs(x - p.downX) > dp(spaceSwipeDist) && abs(y - p.sy) < abs(x - p.downX) * 0.5f) {
                p.cursor = true
                removeCallbacks(p.longRun)
                previewKey = null
                performTick()
                listener?.onLangStep(if (x > p.downX) 1 else -1)
            }
            return
        }
        if (k.type == T_SPACE && spaceSwipe == 1) {
            if (!p.cursor && abs(x - p.downX) > slop * 2f) {
                p.cursor = true
                p.cursorAcc = 0f
                p.lastX = x
                removeCallbacks(p.longRun)
                previewKey = null
            }
            if (p.cursor) {
                p.cursorAcc += x - p.lastX
                p.lastX = x
                val step = dp(cursorStepDp)
                val n = (p.cursorAcc / step).toInt()
                if (n != 0) {
                    p.cursorAcc -= n * step
                    listener?.onCursorSteps(n)
                    performTick()
                }
            }
            return
        }
        if (k.type == T_SPACE) return
        if (!p.fired && !p.longDone) {
            val nk = findKey(x, y)
            if (nk != null && nk !== k) {
                removeCallbacks(p.longRun)
                removeCallbacks(p.repRun)
                k.pressed = false
                // Координаты для пространственной коррекции — текущая точка пальца.
                p.downX = x
                p.downY = y
                press(p, nk)
            }
        }
    }

    private fun startSwipe(p: Ptr, x: Float, y: Float) {
        removeCallbacks(p.longRun)
        removeCallbacks(p.repRun)
        if (p.fired) listener?.onRetract()
        p.fired = false
        p.swipe = true
        p.key?.pressed = false
        previewKey = null
        val now = SystemClock.uptimeMillis()
        val t = Trail()
        t.add(p.sx, p.sy, now - 1)
        t.add(x, y, now)
        p.trail = t
        trails.add(t)
        performTick()
        invalidate()
    }

    private fun up(id: Int, x: Float, cancel: Boolean) {
        val p = ptrs.get(id) ?: return
        ptrs.remove(id)
        removeCallbacks(p.longRun)
        removeCallbacks(p.repRun)
        removeCallbacks(p.clearRun)
        val tr = p.trail
        if (tr != null) {
            tr.ended = true
            tr.endT = SystemClock.uptimeMillis()
            if (!cancel && p.swipe) listener?.onSwipe(tr.xs, tr.ys, tr.n)
        }
        val k = p.key
        if (k != null) {
            k.pressed = false
            if (!cancel && p.clearHover) {
                listener?.onClearAll()
            } else if (!cancel && !p.swipe) {
                val a = p.alts
                if (a != null) {
                    listener?.onKeyAt(k, a[p.altSel], x, y)
                } else if (!p.fired && !p.longDone && !p.cursor) {
                    if (k.type == T_SPACE && spaceArrows2) {
                        val rel = (x - k.rect.left) / k.rect.width()
                        if (rel < 0.17f) listener?.onLangStep(-1)
                        else if (rel > 0.83f) listener?.onLangStep(1)
                        else listener?.onKeyAt(k, null, x, y)
                    } else {
                        listener?.onKeyAt(k, null, x, y)
                    }
                }
            }
            if (previewKey === k) previewKey = null
        }
        if (altPtr === p) altPtr = null
        invalidate()
    }

    private fun cancelAll() {
        for (i in ptrs.size() - 1 downTo 0) {
            val p = ptrs.valueAt(i)
            removeCallbacks(p.longRun)
            removeCallbacks(p.repRun)
            removeCallbacks(p.clearRun)
            p.key?.pressed = false
            p.trail?.let { it.ended = true; it.endT = SystemClock.uptimeMillis() }
        }
        ptrs.clear()
        previewKey = null
        altPtr = null
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelAll()
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ отклик

    @Suppress("DEPRECATION")
    private fun feedback(k: Key) {
        if (hapticMs > 0) {
            try {
                val v = vibrator ?: (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator).also { vibrator = it }
                v?.vibrate(VibrationEffect.createOneShot(hapticMs.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            } catch (e: Exception) {
            }
        }
        if (soundOn) {
            val am = audio ?: (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager).also { audio = it }
            val fx = when (k.type) {
                T_SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                T_DEL -> AudioManager.FX_KEYPRESS_DELETE
                T_ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            am?.playSoundEffect(fx, -1f)
        }
    }

    private fun performTick() {
        if (hapticMs > 0) {
            performHapticFeedback(
                android.view.HapticFeedbackConstants.CLOCK_TICK,
                android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }
    }
}

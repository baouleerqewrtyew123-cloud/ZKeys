package com.zkeys.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Верхний ряд: навигация по тексту (как в референсе). */
class ToolbarView(ctx: Context) : View(ctx) {
    interface Listener {
        fun onTool(id: String, long: Boolean)
    }

    var listener: Listener? = null
    var selMode = false
        set(v) {
            field = v
            invalidate()
        }
    var theme: Theme = Theme()
        set(v) {
            field = v
            requestLayout()
            invalidate()
        }

    private val ids = arrayOf("home", "select", "up", "left", "selall", "right", "down", "copy", "clip", "end")
    private val repeatable = setOf("up", "left", "right", "down")
    private var pressed = -1
    private var longFired = false
    private val dens = ctx.resources.displayMetrics.density
    private val iconP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = RectF()

    private val longRun = Runnable {
        if (pressed >= 0 && ids[pressed] == "clip") {
            longFired = true
            listener?.onTool("clip", true)
        }
    }
    private val repRun = object : Runnable {
        override fun run() {
            if (pressed >= 0) {
                listener?.onTool(ids[pressed], false)
                postDelayed(this, 55)
            }
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (theme.num("barH") * dens).toInt())
    }

    private fun idx(x: Float): Int = (x / (width.toFloat() / ids.size)).toInt().coerceIn(0, ids.size - 1)

    override fun onDraw(c: Canvas) {
        val cw = width.toFloat() / ids.size
        val s = height * 0.42f
        for (i in ids.indices) {
            val cx = cw * i + cw / 2f
            val cy = height / 2f
            val active = (ids[i] == "select" && selMode)
            if (i == pressed || active) {
                tmp.set(cx - cw * 0.42f, cy - height * 0.4f, cx + cw * 0.42f, cy + height * 0.4f)
                fillP.color = if (active) theme.color("accent") else theme.color("keyBgPressed")
                if (active) fillP.alpha = 90
                c.drawRoundRect(tmp, height * 0.4f, height * 0.4f, fillP)
            }
            iconP.color = if (active) theme.color("accent") else theme.color("hintText")
            if (i == pressed) iconP.color = theme.color("keyText")
            Icons.draw(c, ids[i], cx, cy, s, iconP)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = idx(e.x)
                longFired = false
                val id = ids[pressed]
                if (id == "clip") {
                    postDelayed(longRun, 400)
                } else {
                    listener?.onTool(id, false)
                    if (id in repeatable) postDelayed(repRun, 380)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                if (pressed >= 0 && ids[pressed] == "clip" && !longFired) listener?.onTool("clip", false)
                clear()
            }
            MotionEvent.ACTION_CANCEL -> clear()
        }
        return true
    }

    private fun clear() {
        pressed = -1
        removeCallbacks(longRun)
        removeCallbacks(repRun)
        invalidate()
    }
}

/** Ряд подсказок: [меню][ИИ] слова… [Исправить][эмодзи]. */
class StripView(ctx: Context) : View(ctx) {
    interface Listener {
        fun onSuggestion(s: String)
        fun onMenu()
        fun onAi()
        fun onFix()
        fun onEmoji()
    }

    var listener: Listener? = null
    var theme: Theme = Theme()
        set(v) {
            field = v
            applyTheme()
        }
    var fixLabel: String? = null
        set(v) {
            field = v
            layoutItems()
            invalidate()
        }
    var busy = false
        set(v) {
            field = v
            invalidate()
        }

    private var sugg: List<String> = emptyList()
    private var typed = false
    private val dens = ctx.resources.displayMetrics.density
    private val sdens = ctx.resources.displayMetrics.scaledDensity
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val pillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val divP = Paint()
    private val menuR = RectF()
    private val aiR = RectF()
    private val fixR = RectF()
    private val emojiR = RectF()
    private var slots = ArrayList<RectF>()
    private var shown = ArrayList<String>()
    private var pressedRegion = 0 // 0 none, 1 menu, 2 ai, 3 fix, 4 emoji, 10+i suggestion
    private var textOff = 0f

    init {
        applyTheme()
    }

    fun setSuggestions(list: List<String>, typedFirst: Boolean) {
        if (list == sugg && typed == typedFirst) return
        sugg = list
        typed = typedFirst
        layoutItems()
        invalidate()
    }

    private fun applyTheme() {
        textP.typeface = Fonts.make(context, theme.choice("font"), theme.num("fontWeight").toInt(), theme.bool("fontItalic"))
        textP.textSize = theme.num("stripSize") * sdens
        textOff = -(textP.fontMetrics.ascent + textP.fontMetrics.descent) / 2f
        divP.color = theme.color("border")
        requestLayout()
        layoutItems()
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (theme.num("barH") * dens * 1.1f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        layoutItems()
    }

    private fun layoutItems() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        val ic = h * 0.86f
        val pad = dens * 2
        menuR.set(pad, (h - ic) / 2, pad + ic, (h + ic) / 2)
        aiR.set(menuR.right + dens, menuR.top, menuR.right + dens + ic, menuR.bottom)
        var left = aiR.right + dens * 4
        var right = w - pad
        emojiR.set(right - ic, menuR.top, right, menuR.bottom)
        right = emojiR.left - dens
        val fl = fixLabel
        if (fl != null) {
            textP.textSize = 13f * sdens
            val tw = textP.measureText(fl) + ic * 0.55f + dens * 20
            fixR.set(max(left + dens * 60, right - tw), menuR.top + dens * 2, right, menuR.bottom - dens * 2)
            right = fixR.left - dens * 4
            textP.textSize = theme.num("stripSize") * sdens
        } else {
            fixR.setEmpty()
        }
        slots = ArrayList()
        shown = ArrayList()
        val n = min(sugg.size, if (right - left > dens * 280) 4 else 3)
        if (n > 0 && right > left) {
            val cw = (right - left) / n
            for (i in 0 until n) {
                slots.add(RectF(left + cw * i, 0f, left + cw * (i + 1), h))
                shown.add(TextUtils.ellipsize(sugg[i], android.text.TextPaint(textP), cw - dens * 12, TextUtils.TruncateAt.END).toString())
            }
        }
    }

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val hint = theme.color("hintText")
        val keyT = theme.color("keyText")
        // иконки слева
        drawIconBtn(c, menuR, "grid", if (pressedRegion == 1) keyT else hint, pressedRegion == 1)
        drawIconBtn(c, aiR, "sparkle", if (busy) theme.color("accent") else (if (pressedRegion == 2) keyT else hint), pressedRegion == 2)
        drawIconBtn(c, emojiR, "emoji", if (pressedRegion == 4) keyT else hint, pressedRegion == 4)
        // подсказки
        textP.textSize = theme.num("stripSize") * sdens
        for (i in slots.indices) {
            val r = slots[i]
            if (pressedRegion == 10 + i) {
                pillP.color = theme.color("keyBgPressed")
                c.drawRoundRect(r.left + dens * 2, h * 0.12f, r.right - dens * 2, h * 0.88f, h * 0.4f, h * 0.4f, pillP)
            }
            textP.isFakeBoldText = (i == 0 && typed)
            textP.color = if (i == 0 && typed) keyT else theme.color("specialText")
            c.drawText(shown[i], r.centerX(), r.centerY() + textOff, textP)
            if (i > 0) {
                divP.alpha = 90
                c.drawRect(r.left, h * 0.3f, r.left + 1f, h * 0.7f, divP)
            }
        }
        textP.isFakeBoldText = false
        // пилюля «Исправить»
        val fl = fixLabel
        if (fl != null && !fixR.isEmpty) {
            pillP.color = if (pressedRegion == 3) theme.color("keyBgPressed") else theme.color("pillBg")
            c.drawRoundRect(fixR, fixR.height() / 2, fixR.height() / 2, pillP)
            iconP.color = theme.color("accent")
            val isz = fixR.height() * 0.42f
            Icons.draw(c, "sparkle", fixR.left + fixR.height() * 0.5f, fixR.centerY(), isz, iconP, true)
            textP.textSize = 13f * sdens
            textP.color = if (busy) theme.color("accent") else theme.color("pillText")
            val tx = fixR.left + fixR.height() * 0.85f + (fixR.width() - fixR.height() * 0.85f) / 2f
            c.drawText(if (busy) "…" else fl, tx, fixR.centerY() + textOff * 0.82f, textP)
            textP.textSize = theme.num("stripSize") * sdens
        }
    }

    private fun drawIconBtn(c: Canvas, r: RectF, name: String, color: Int, pressed: Boolean) {
        if (r.isEmpty) return
        if (pressed) {
            pillP.color = theme.color("keyBgPressed")
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, pillP)
        }
        iconP.color = color
        Icons.draw(c, name, r.centerX(), r.centerY(), r.height() * 0.46f, iconP, name == "sparkle")
    }

    private fun regionAt(x: Float, y: Float): Int {
        if (menuR.contains(x, y)) return 1
        if (aiR.contains(x, y)) return 2
        if (!fixR.isEmpty && fixR.contains(x, y)) return 3
        if (emojiR.contains(x, y)) return 4
        for (i in slots.indices) if (x >= slots[i].left && x < slots[i].right) return 10 + i
        return 0
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedRegion = regionAt(e.x, e.y)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (regionAt(e.x, e.y) != pressedRegion && pressedRegion != 0) {
                    pressedRegion = 0
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val r = pressedRegion
                pressedRegion = 0
                invalidate()
                when {
                    r == 1 -> listener?.onMenu()
                    r == 2 -> listener?.onAi()
                    r == 3 -> listener?.onFix()
                    r == 4 -> listener?.onEmoji()
                    r >= 10 && r - 10 < sugg.size -> listener?.onSuggestion(sugg[r - 10])
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedRegion = 0
                invalidate()
            }
        }
        return true
    }
}

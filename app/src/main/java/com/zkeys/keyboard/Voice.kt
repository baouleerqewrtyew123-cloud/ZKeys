package com.zkeys.keyboard

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Живая диктовка через SpeechRecognizer. Всё — в главном потоке. */
class VoiceController(private val ctx: Context, private val cb: Callback) {
    interface Callback {
        fun onText(text: String)
        fun onLevel(rms: Float)
        fun onError(msg: String, needPermission: Boolean)
    }

    private val h = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var active = false
    private var locale = "ru-RU"
    private var punct = true
    private var continuous = true
    private var committed = ""
    private var partial = ""
    private var errors = 0

    val text: String get() = (committed + (if (partial.isNotEmpty()) (if (committed.isNotEmpty()) " " else "") + partial else "")).trim()

    fun start(loc: String, punctuation: Boolean, cont: Boolean) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            cb.onError("На телефоне нет службы распознавания речи", false)
            return
        }
        locale = loc
        punct = punctuation
        continuous = cont
        active = true
        committed = ""
        partial = ""
        errors = 0
        try {
            val r = SpeechRecognizer.createSpeechRecognizer(ctx)
            r.setRecognitionListener(listener)
            rec = r
            listen()
        } catch (e: Exception) {
            cb.onError("Не удалось запустить распознавание", false)
        }
    }

    private fun listen() {
        if (!active) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        if (punct && Build.VERSION.SDK_INT >= 33) i.putExtra("android.speech.extra.ENABLE_FORMATTING", "quality")
        i.putExtra("android.speech.extras.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 2500L)
        i.putExtra("android.speech.extras.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", 2500L)
        try {
            rec?.startListening(i)
        } catch (e: Exception) {
            cb.onError("Ошибка распознавания", false)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) = cb.onLevel(rmsdB)
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(r: Bundle?) {
            val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
            partial = t
            errors = 0
            cb.onText(text)
        }

        override fun onResults(r: Bundle?) {
            val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                committed = (committed + " " + t).trim()
                errors = 0
            }
            partial = ""
            cb.onText(text)
            if (active && continuous) h.postDelayed({ listen() }, 120)
        }

        override fun onError(code: Int) {
            partial = ""
            if (!active) return
            when (code) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    cb.onError("Нужен доступ к микрофону", true)
                }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (continuous && ++errors < 6) h.postDelayed({ listen() }, 150)
                    else cb.onError("Ничего не слышно. Нажмите галочку или говорите ещё раз", false)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    if (++errors < 5) h.postDelayed({ rec?.cancel(); listen() }, 300)
                    else cb.onError("Служба распознавания занята", false)
                }
                else -> cb.onError("Ошибка распознавания ($code)", false)
            }
        }
    }

    fun clearText() {
        committed = ""
        partial = ""
        cb.onText("")
        try { rec?.cancel() } catch (e: Exception) {}
        h.postDelayed({ listen() }, 150)
    }

    /** Остановить и вернуть всё распознанное. */
    fun finish(): String {
        val t = text
        stop()
        return t
    }

    fun stop() {
        active = false
        h.removeCallbacksAndMessages(null)
        try {
            rec?.cancel()
            rec?.destroy()
        } catch (e: Exception) {
        }
        rec = null
    }
}

/** Экран диктовки: кнопки, текст по центру и «волна» из точек, которая дышит от громкости голоса. */
class VoiceView(ctx: Context, private val t: Theme, private val cb: Callback) : View(ctx) {
    interface Callback {
        fun onBack()
        fun onDone()
        fun onDiscard()
    }

    var hint = "Говорите…"
        set(v) { field = v; invalidate() }
    var text = ""
        set(v) { field = v; buildLayout(); invalidate() }
    var message: String? = null
        set(v) { field = v; buildLayout(); invalidate() }
    private var target = 0f
    private var lvl = 0f
    private val dens = ctx.resources.displayMetrics.density
    private val sdens = ctx.resources.displayMetrics.scaledDensity
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ico = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private var layout: StaticLayout? = null
    private val backR = RectF()
    private val doneR = RectF()
    private val trashR = RectF()
    private var down = 0
    private var attached = false
    private val t0 = SystemClock.uptimeMillis()

    fun level(rms: Float) {
        target = ((rms + 2f) / 12f).coerceIn(0f, 1f)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        attached = false
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val b = 44f * dens
        val m = 10f * dens
        backR.set(m, m, m + b, m + b)
        doneR.set(w - m - b, m, w - m, m + b)
        trashR.set(w - m - b, h - m - b, w - m, h - m)
        buildLayout()
    }

    private fun buildLayout() {
        val w = width - (48f * dens).toInt()
        if (w <= 0) return
        tp.color = t.color("keyText")
        tp.textSize = 21f * sdens
        val s = if (text.isEmpty()) (message ?: hint) else text
        tp.alpha = if (text.isEmpty()) 150 else 255
        layout = StaticLayout.Builder.obtain(s, 0, s.length, tp, w).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        lvl += (target - lvl) * 0.12f
        target *= 0.97f
        val tt = (SystemClock.uptimeMillis() - t0) / 1000f

        // кнопки
        fillP.color = t.color("pillBg")
        c.drawCircle(backR.centerX(), backR.centerY(), backR.width() / 2f, fillP)
        ico.color = t.color("keyText")
        Icons.draw(c, "keyboard", backR.centerX(), backR.centerY(), backR.width() * 0.5f, ico)
        fillP.color = t.color("accent")
        c.drawCircle(doneR.centerX(), doneR.centerY(), doneR.width() / 2f, fillP)
        ico.color = 0xFFFFFFFF.toInt()
        Icons.draw(c, "check", doneR.centerX(), doneR.centerY(), doneR.width() * 0.46f, ico)
        ico.color = t.color("hintText")
        Icons.draw(c, "trash", trashR.centerX(), trashR.centerY(), trashR.width() * 0.46f, ico)

        // текст: показываем хвост, если не влезает
        val lay = layout
        if (lay != null) {
            val top = backR.bottom + 8f * dens
            val bottom = h * 0.58f
            val avail = bottom - top
            c.save()
            c.clipRect(0f, top, w, bottom)
            val dy = if (lay.height > avail) avail - lay.height else (avail - lay.height) / 2f
            c.translate(24f * dens, top + dy)
            lay.draw(c)
            c.restore()
        }

        // волна из точек в перспективе
        val cols = 46
        val rows = 13
        val ytop = h * 0.60f
        val ybot = h - 6f * dens
        val col = t.color("keyText")
        val acc = t.color("accent")
        for (r in 0 until rows) {
            val k = r / (rows - 1f)
            val persp = k * k * 0.85f + 0.15f
            val y0 = ytop + (ybot - ytop) * (k * k)
            val span = w * (0.45f + 0.75f * k)
            val amp = (6f + 26f * lvl) * dens * persp
            for (i in 0 until cols) {
                val u = i / (cols - 1f)
                val x = w / 2f + (u - 0.5f) * span
                val wave = sin(i * 0.42f + tt * 2.2f + r * 0.7f) + 0.6f * sin(i * 0.17f - tt * 1.3f + r * 0.4f)
                val y = y0 - wave * amp * (0.35f + lvl)
                val hi = (wave + 1.6f) / 3.2f
                dot.color = if (hi > 0.78f && lvl > 0.15f) acc else col
                dot.alpha = (30 + 170 * persp * (0.4f + 0.6f * hi)).toInt().coerceIn(0, 255)
                c.drawCircle(x, y, (0.9f + 1.5f * persp) * dens, dot)
            }
        }
        if (attached) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        fun hit(x: Float, y: Float) = when {
            backR.contains(x, y) -> 1
            doneR.contains(x, y) -> 2
            trashR.contains(x, y) -> 3
            else -> 0
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> down = hit(e.x, e.y)
            MotionEvent.ACTION_UP -> {
                val u = hit(e.x, e.y)
                if (u != 0 && u == down) when (u) {
                    1 -> cb.onBack()
                    2 -> cb.onDone()
                    else -> cb.onDiscard()
                }
                down = 0
            }
            MotionEvent.ACTION_CANCEL -> down = 0
        }
        return true
    }
}

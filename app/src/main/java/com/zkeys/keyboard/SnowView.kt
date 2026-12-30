package com.zkeys.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Падающий снег / мерцающие звёзды. Не перехватывает касания. Анимация идёт, только пока окно видно. */
class SnowView(ctx: Context) : View(ctx) {
    private val dens = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(System.nanoTime())

    private var cnt = 0
    private var fx = FloatArray(0)
    private var fy = FloatArray(0)
    private var fr = FloatArray(0)
    private var fv = FloatArray(0)
    private var fp = FloatArray(0)
    private var fa = FloatArray(0)

    private var sizeDp = 2.2f
    private var speed = 1f
    private var sway = 1f
    private var wind = 0f
    private var twinkle = true
    private var color = Color.WHITE
    private var enabled = false
    private var winVisible = true
    private var last = 0L

    fun config(t: Theme) {
        enabled = t.bool("snow")
        sizeDp = t.num("snowSize")
        speed = t.num("snowSpeed")
        sway = t.num("snowSway")
        wind = t.num("snowWind")
        twinkle = t.bool("snowTwinkle")
        color = t.color("snowColor")
        val n = t.num("snowCount").toInt()
        if (n != cnt) {
            val oldX = fx; val oldY = fy
            cnt = n
            fx = FloatArray(n); fy = FloatArray(n); fr = FloatArray(n)
            fv = FloatArray(n); fp = FloatArray(n); fa = FloatArray(n)
            for (i in 0 until n) {
                if (i < oldX.size) { fx[i] = oldX[i]; fy[i] = oldY[i] } else { fx[i] = rnd.nextFloat(); fy[i] = rnd.nextFloat() }
                fr[i] = 0.4f + rnd.nextFloat() * 0.9f
                fv[i] = 0.5f + rnd.nextFloat() * 0.9f
                fp[i] = rnd.nextFloat() * (2f * PI.toFloat())
                fa[i] = 0.4f + rnd.nextFloat() * 0.6f
            }
        }
        visibility = if (enabled) VISIBLE else GONE
        invalidate()
    }

    // Не раздуваем родителя (WRAP_CONTENT): без этого окно клавиатуры растягивалось на весь экран.
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(wSpec) else 0
        val h = if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(hSpec) else 0
        setMeasuredDimension(w, h)
    }

    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        winVisible = v == VISIBLE
        last = 0L
        if (winVisible) postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        if (!enabled || cnt == 0) return
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 16f else (now - last).coerceAtMost(50L).toFloat()
        last = now
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val baseA = Color.alpha(color)
        val tsec = now / 1000f
        for (i in 0 until cnt) {
            // вертикальная скорость: доля высоты в секунду
            fy[i] += (0.16f * speed * fv[i]) * dt / 1000f * (300f * dens / h).coerceIn(0.6f, 3f)
            fp[i] += dt / 1000f * (0.8f + fv[i])
            fx[i] += (sin(fp[i]) * 0.012f * sway + wind * 0.02f * fv[i]) * dt / 1000f * 3f
            if (fy[i] > 1.05f) { fy[i] = -0.05f; fx[i] = rnd.nextFloat() }
            if (fx[i] > 1.05f) fx[i] = -0.05f
            if (fx[i] < -0.05f) fx[i] = 1.05f
            var a = fa[i]
            if (twinkle) a *= 0.55f + 0.45f * sin(tsec * (1.5f + fv[i]) + fp[i] * 3f)
            paint.color = (color and 0x00FFFFFF) or ((baseA * a).toInt().coerceIn(0, 255) shl 24)
            c.drawCircle(fx[i] * w, fy[i] * h, sizeDp * dens * fr[i], paint)
        }
        if (winVisible) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(e: android.view.MotionEvent?): Boolean = false
}

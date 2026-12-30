package com.zkeys.keyboard

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Иконки, нарисованные кодом (без файлов ресурсов). Цвет задаёт вызывающий через paint.color. */
object Icons {
    private val path = Path()
    private val rf = RectF()
    private var dash: DashPathEffect? = null

    private fun stroke(p: Paint, s: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.1f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    private fun fill(p: Paint) {
        p.style = Paint.Style.FILL
    }

    fun draw(c: Canvas, name: String, cx: Float, cy: Float, s: Float, p: Paint, filled: Boolean = false) {
        val u = s / 2f
        stroke(p, s)
        when (name) {
            "shift" -> {
                path.reset()
                path.moveTo(cx, cy - u)
                path.lineTo(cx + u, cy)
                path.lineTo(cx + u * 0.45f, cy)
                path.lineTo(cx + u * 0.45f, cy + u * 0.9f)
                path.lineTo(cx - u * 0.45f, cy + u * 0.9f)
                path.lineTo(cx - u * 0.45f, cy)
                path.lineTo(cx - u, cy)
                path.close()
                if (filled) fill(p)
                c.drawPath(path, p)
            }
            "del" -> {
                path.reset()
                path.moveTo(cx - u, cy)
                path.lineTo(cx - u * 0.4f, cy - u * 0.7f)
                path.lineTo(cx + u, cy - u * 0.7f)
                path.lineTo(cx + u, cy + u * 0.7f)
                path.lineTo(cx - u * 0.4f, cy + u * 0.7f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(cx - u * 0.05f, cy - u * 0.3f, cx + u * 0.55f, cy + u * 0.3f, p)
                c.drawLine(cx - u * 0.05f, cy + u * 0.3f, cx + u * 0.55f, cy - u * 0.3f, p)
            }
            "enter" -> {
                path.reset()
                path.moveTo(cx + u, cy - u * 0.6f)
                path.lineTo(cx + u, cy + u * 0.2f)
                path.lineTo(cx - u * 0.8f, cy + u * 0.2f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(cx - u * 0.35f, cy - u * 0.25f)
                path.lineTo(cx - u * 0.8f, cy + u * 0.2f)
                path.lineTo(cx - u * 0.35f, cy + u * 0.65f)
                c.drawPath(path, p)
            }
            "globe" -> {
                c.drawCircle(cx, cy, u * 0.92f, p)
                rf.set(cx - u * 0.42f, cy - u * 0.92f, cx + u * 0.42f, cy + u * 0.92f)
                c.drawOval(rf, p)
                c.drawLine(cx - u * 0.92f, cy, cx + u * 0.92f, cy, p)
                c.drawLine(cx - u * 0.78f, cy - u * 0.45f, cx + u * 0.78f, cy - u * 0.45f, p)
                c.drawLine(cx - u * 0.78f, cy + u * 0.45f, cx + u * 0.78f, cy + u * 0.45f, p)
            }
            "mic" -> {
                rf.set(cx - u * 0.3f, cy - u, cx + u * 0.3f, cy + u * 0.3f)
                c.drawRoundRect(rf, u * 0.3f, u * 0.3f, p)
                rf.set(cx - u * 0.65f, cy - u * 0.4f, cx + u * 0.65f, cy + u * 0.65f)
                c.drawArc(rf, 0f, 180f, false, p)
                c.drawLine(cx, cy + u * 0.65f, cx, cy + u, p)
                c.drawLine(cx - u * 0.3f, cy + u, cx + u * 0.3f, cy + u, p)
            }
            "sparkle" -> {
                fill(p)
                star(c, cx - u * 0.15f, cy + u * 0.15f, u * 0.85f, p)
                star(c, cx + u * 0.62f, cy - u * 0.62f, u * 0.38f, p)
            }
            "grid" -> {
                val a = u * 0.8f
                val g = u * 0.14f
                rf.set(cx - a - g, cy - a - g, cx - g, cy - g); c.drawRoundRect(rf, g * 2, g * 2, p)
                rf.set(cx + g, cy - a - g, cx + a + g, cy - g); c.drawRoundRect(rf, g * 2, g * 2, p)
                rf.set(cx - a - g, cy + g, cx - g, cy + a + g); c.drawRoundRect(rf, g * 2, g * 2, p)
                rf.set(cx + g, cy + g, cx + a + g, cy + a + g); c.drawRoundRect(rf, g * 2, g * 2, p)
            }
            "emoji" -> {
                c.drawCircle(cx, cy, u * 0.92f, p)
                fill(p)
                c.drawCircle(cx - u * 0.33f, cy - u * 0.25f, u * 0.09f, p)
                c.drawCircle(cx + u * 0.33f, cy - u * 0.25f, u * 0.09f, p)
                stroke(p, s)
                rf.set(cx - u * 0.5f, cy - u * 0.35f, cx + u * 0.5f, cy + u * 0.5f)
                c.drawArc(rf, 20f, 140f, false, p)
            }
            "left" -> chevron(c, cx, cy, u, 0f, p)
            "up" -> chevron(c, cx, cy, u, 90f, p)
            "right" -> chevron(c, cx, cy, u, 180f, p)
            "down" -> chevron(c, cx, cy, u, 270f, p)
            "home" -> {
                c.drawLine(cx - u * 0.8f, cy - u * 0.7f, cx - u * 0.8f, cy + u * 0.7f, p)
                chevron(c, cx + u * 0.25f, cy, u * 0.75f, 0f, p)
            }
            "end" -> {
                c.drawLine(cx + u * 0.8f, cy - u * 0.7f, cx + u * 0.8f, cy + u * 0.7f, p)
                chevron(c, cx - u * 0.25f, cy, u * 0.75f, 180f, p)
            }
            "select" -> {
                val d = dash ?: DashPathEffect(floatArrayOf(u * 0.35f, u * 0.3f), 0f).also { dash = it }
                p.pathEffect = d
                rf.set(cx - u * 0.85f, cy - u * 0.85f, cx + u * 0.85f, cy + u * 0.85f)
                c.drawRoundRect(rf, u * 0.15f, u * 0.15f, p)
                p.pathEffect = null
            }
            "selall" -> {
                val d = dash ?: DashPathEffect(floatArrayOf(u * 0.35f, u * 0.3f), 0f).also { dash = it }
                p.pathEffect = d
                rf.set(cx - u * 0.85f, cy - u * 0.85f, cx + u * 0.85f, cy + u * 0.85f)
                c.drawRoundRect(rf, u * 0.15f, u * 0.15f, p)
                p.pathEffect = null
                c.drawLine(cx - u * 0.35f, cy - u * 0.35f, cx + u * 0.35f, cy - u * 0.35f, p)
                c.drawLine(cx, cy - u * 0.35f, cx, cy + u * 0.4f, p)
            }
            "copy" -> {
                rf.set(cx - u * 0.35f, cy - u * 0.35f, cx + u * 0.85f, cy + u * 0.85f)
                c.drawRoundRect(rf, u * 0.2f, u * 0.2f, p)
                path.reset()
                path.moveTo(cx - u * 0.1f, cy - u * 0.35f)
                path.lineTo(cx - u * 0.1f, cy - u * 0.7f)
                path.quadTo(cx - u * 0.1f, cy - u * 0.85f, cx - u * 0.25f, cy - u * 0.85f)
                path.lineTo(cx - u * 0.7f, cy - u * 0.85f)
                path.quadTo(cx - u * 0.85f, cy - u * 0.85f, cx - u * 0.85f, cy - u * 0.7f)
                path.lineTo(cx - u * 0.85f, cy + u * 0.45f)
                path.quadTo(cx - u * 0.85f, cy + u * 0.6f, cx - u * 0.7f, cy + u * 0.6f)
                path.lineTo(cx - u * 0.35f, cy + u * 0.6f)
                c.drawPath(path, p)
            }
            "clip" -> {
                rf.set(cx - u * 0.7f, cy - u * 0.75f, cx + u * 0.7f, cy + u)
                c.drawRoundRect(rf, u * 0.18f, u * 0.18f, p)
                rf.set(cx - u * 0.3f, cy - u * 0.98f, cx + u * 0.3f, cy - u * 0.55f)
                c.drawRoundRect(rf, u * 0.12f, u * 0.12f, p)
                c.drawLine(cx - u * 0.35f, cy, cx + u * 0.35f, cy, p)
                c.drawLine(cx - u * 0.35f, cy + u * 0.4f, cx + u * 0.2f, cy + u * 0.4f, p)
            }
            "trash" -> {
                c.drawLine(cx - u * 0.85f, cy - u * 0.6f, cx + u * 0.85f, cy - u * 0.6f, p)
                c.drawLine(cx - u * 0.3f, cy - u * 0.6f, cx - u * 0.3f, cy - u * 0.9f, p)
                c.drawLine(cx + u * 0.3f, cy - u * 0.6f, cx + u * 0.3f, cy - u * 0.9f, p)
                c.drawLine(cx - u * 0.3f, cy - u * 0.9f, cx + u * 0.3f, cy - u * 0.9f, p)
                path.reset()
                path.moveTo(cx - u * 0.65f, cy - u * 0.6f)
                path.lineTo(cx - u * 0.55f, cy + u * 0.9f)
                path.lineTo(cx + u * 0.55f, cy + u * 0.9f)
                path.lineTo(cx + u * 0.65f, cy - u * 0.6f)
                c.drawPath(path, p)
                c.drawLine(cx - u * 0.2f, cy - u * 0.2f, cx - u * 0.2f, cy + u * 0.5f, p)
                c.drawLine(cx + u * 0.2f, cy - u * 0.2f, cx + u * 0.2f, cy + u * 0.5f, p)
            }
            "check" -> {
                path.reset()
                path.moveTo(cx - u * 0.75f, cy + u * 0.05f)
                path.lineTo(cx - u * 0.2f, cy + u * 0.6f)
                path.lineTo(cx + u * 0.8f, cy - u * 0.55f)
                c.drawPath(path, p)
            }
            "search" -> {
                c.drawCircle(cx - u * 0.12f, cy - u * 0.12f, u * 0.62f, p)
                c.drawLine(cx + u * 0.34f, cy + u * 0.34f, cx + u * 0.9f, cy + u * 0.9f, p)
            }
            "keyboard" -> {
                rf.set(cx - u * 0.95f, cy - u * 0.65f, cx + u * 0.95f, cy + u * 0.65f)
                c.drawRoundRect(rf, u * 0.2f, u * 0.2f, p)
                fill(p)
                for (i in -2..2) c.drawCircle(cx + i * u * 0.33f, cy - u * 0.25f, u * 0.07f, p)
                for (i in -1..1) c.drawCircle(cx + i * u * 0.33f, cy + u * 0.02f, u * 0.07f, p)
                stroke(p, s)
                c.drawLine(cx - u * 0.4f, cy + u * 0.38f, cx + u * 0.4f, cy + u * 0.38f, p)
            }
            "gear" -> {
                c.drawCircle(cx, cy, u * 0.3f, p)
                c.drawCircle(cx, cy, u * 0.66f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val ca = Math.cos(a).toFloat()
                    val sa = Math.sin(a).toFloat()
                    c.drawLine(cx + ca * u * 0.66f, cy + sa * u * 0.66f, cx + ca * u * 0.97f, cy + sa * u * 0.97f, p)
                }
            }
            "palette" -> {
                c.drawCircle(cx, cy, u * 0.92f, p)
                fill(p)
                c.drawCircle(cx - u * 0.42f, cy - u * 0.2f, u * 0.12f, p)
                c.drawCircle(cx - u * 0.05f, cy - u * 0.5f, u * 0.12f, p)
                c.drawCircle(cx + u * 0.4f, cy - u * 0.2f, u * 0.12f, p)
                c.drawCircle(cx - u * 0.3f, cy + u * 0.3f, u * 0.12f, p)
                stroke(p, s)
            }
            "snow" -> {
                for (i in 0 until 3) {
                    val a = Math.toRadians(i * 60.0)
                    val ca = Math.cos(a).toFloat() * u * 0.95f
                    val sa = Math.sin(a).toFloat() * u * 0.95f
                    c.drawLine(cx - ca, cy - sa, cx + ca, cy + sa, p)
                }
                c.drawCircle(cx, cy, u * 0.18f, p)
            }
            "onehand" -> {
                rf.set(cx - u * 0.45f, cy - u * 0.95f, cx + u * 0.45f, cy + u * 0.95f)
                c.drawRoundRect(rf, u * 0.18f, u * 0.18f, p)
                c.drawLine(cx - u * 0.2f, cy + u * 0.65f, cx + u * 0.2f, cy + u * 0.65f, p)
                chevron(c, cx - u * 0.1f, cy - u * 0.1f, u * 0.5f, 0f, p)
            }
            "translate" -> {
                c.drawLine(cx - u * 0.85f, cy - u * 0.4f, cx + u * 0.85f, cy - u * 0.4f, p)
                c.drawLine(cx + u * 0.5f, cy - u * 0.75f, cx + u * 0.85f, cy - u * 0.4f, p)
                c.drawLine(cx + u * 0.5f, cy - u * 0.05f, cx + u * 0.85f, cy - u * 0.4f, p)
                c.drawLine(cx + u * 0.85f, cy + u * 0.4f, cx - u * 0.85f, cy + u * 0.4f, p)
                c.drawLine(cx - u * 0.5f, cy + u * 0.05f, cx - u * 0.85f, cy + u * 0.4f, p)
                c.drawLine(cx - u * 0.5f, cy + u * 0.75f, cx - u * 0.85f, cy + u * 0.4f, p)
            }
            "swipe" -> {
                path.reset()
                path.moveTo(cx - u * 0.9f, cy + u * 0.5f)
                path.cubicTo(cx - u * 0.4f, cy - u * 1.0f, cx + u * 0.1f, cy + u * 1.0f, cx + u * 0.8f, cy - u * 0.5f)
                c.drawPath(path, p)
                fill(p)
                c.drawCircle(cx + u * 0.8f, cy - u * 0.5f, u * 0.14f, p)
                stroke(p, s)
            }
            "wave" -> {
                val hs = floatArrayOf(0.35f, 0.7f, 1f, 0.6f, 0.3f)
                for (i in 0 until 5) {
                    val x = cx + (i - 2) * u * 0.42f
                    c.drawLine(x, cy - u * hs[i] * 0.9f, x, cy + u * hs[i] * 0.9f, p)
                }
            }
            "close" -> {
                c.drawLine(cx - u * 0.7f, cy - u * 0.7f, cx + u * 0.7f, cy + u * 0.7f, p)
                c.drawLine(cx - u * 0.7f, cy + u * 0.7f, cx + u * 0.7f, cy - u * 0.7f, p)
            }
            "sound" -> {
                fill(p)
                path.reset()
                path.moveTo(cx - u * 0.85f, cy - u * 0.3f)
                path.lineTo(cx - u * 0.5f, cy - u * 0.3f)
                path.lineTo(cx - u * 0.05f, cy - u * 0.72f)
                path.lineTo(cx - u * 0.05f, cy + u * 0.72f)
                path.lineTo(cx - u * 0.5f, cy + u * 0.3f)
                path.lineTo(cx - u * 0.85f, cy + u * 0.3f)
                path.close()
                c.drawPath(path, p)
                stroke(p, s)
                rf.set(cx - u * 0.15f, cy - u * 0.55f, cx + u * 0.55f, cy + u * 0.55f)
                c.drawArc(rf, -45f, 90f, false, p)
                rf.set(cx - u * 0.05f, cy - u * 0.9f, cx + u * 0.95f, cy + u * 0.9f)
                c.drawArc(rf, -50f, 100f, false, p)
            }
            "pencil" -> {
                c.drawLine(cx - u * 0.65f, cy + u * 0.65f, cx + u * 0.55f, cy - u * 0.55f, p)
                c.drawLine(cx - u * 0.65f, cy + u * 0.65f, cx - u * 0.85f, cy + u * 0.85f, p)
                c.drawLine(cx + u * 0.35f, cy - u * 0.75f, cx + u * 0.75f, cy - u * 0.35f, p)
                c.drawLine(cx - u * 0.85f, cy + u * 0.95f, cx + u * 0.2f, cy + u * 0.95f, p)
            }
            "hand" -> {
                rf.set(cx - u * 0.24f, cy - u * 0.95f, cx + u * 0.24f, cy + u * 0.25f)
                c.drawRoundRect(rf, u * 0.24f, u * 0.24f, p)
                rf.set(cx - u * 0.62f, cy - u * 0.15f, cx + u * 0.62f, cy + u * 0.85f)
                c.drawRoundRect(rf, u * 0.3f, u * 0.3f, p)
                c.drawLine(cx - u * 0.62f, cy + u * 0.15f, cx - u * 0.86f, cy - u * 0.05f, p)
            }
            "panels" -> {
                rf.set(cx - u * 0.9f, cy - u * 0.85f, cx + u * 0.9f, cy - u * 0.35f)
                c.drawRoundRect(rf, u * 0.15f, u * 0.15f, p)
                rf.set(cx - u * 0.9f, cy - u * 0.15f, cx - u * 0.05f, cy + u * 0.35f)
                c.drawRoundRect(rf, u * 0.15f, u * 0.15f, p)
                rf.set(cx + u * 0.05f, cy - u * 0.15f, cx + u * 0.9f, cy + u * 0.35f)
                c.drawRoundRect(rf, u * 0.15f, u * 0.15f, p)
                rf.set(cx - u * 0.9f, cy + u * 0.5f, cx + u * 0.9f, cy + u * 0.9f)
                c.drawRoundRect(rf, u * 0.15f, u * 0.15f, p)
            }
            "shield" -> {
                path.reset()
                path.moveTo(cx, cy - u * 0.9f)
                path.lineTo(cx + u * 0.75f, cy - u * 0.6f)
                path.lineTo(cx + u * 0.75f, cy + u * 0.05f)
                path.quadTo(cx + u * 0.7f, cy + u * 0.65f, cx, cy + u * 0.95f)
                path.quadTo(cx - u * 0.7f, cy + u * 0.65f, cx - u * 0.75f, cy + u * 0.05f)
                path.lineTo(cx - u * 0.75f, cy - u * 0.6f)
                path.close()
                c.drawPath(path, p)
                c.drawCircle(cx, cy - u * 0.05f, u * 0.16f, p)
                c.drawLine(cx, cy + u * 0.05f, cx, cy + u * 0.35f, p)
            }
            "help" -> {
                c.drawCircle(cx, cy, u * 0.92f, p)
                rf.set(cx - u * 0.34f, cy - u * 0.62f, cx + u * 0.34f, cy + u * 0.05f)
                c.drawArc(rf, 190f, 190f, false, p)
                c.drawLine(cx, cy + u * 0.02f, cx, cy + u * 0.24f, p)
                fill(p)
                c.drawCircle(cx, cy + u * 0.55f, u * 0.1f, p)
                stroke(p, s)
            }
            "download" -> {
                c.drawLine(cx, cy - u * 0.8f, cx, cy + u * 0.3f, p)
                c.drawLine(cx - u * 0.4f, cy - u * 0.1f, cx, cy + u * 0.3f, p)
                c.drawLine(cx + u * 0.4f, cy - u * 0.1f, cx, cy + u * 0.3f, p)
                c.drawLine(cx - u * 0.7f, cy + u * 0.8f, cx + u * 0.7f, cy + u * 0.8f, p)
            }
            "dots" -> {
                fill(p)
                for (col in -1..1 step 2) for (row in -1..1) {
                    c.drawCircle(cx + col * u * 0.22f, cy + row * u * 0.36f, u * 0.09f, p)
                }
            }
            "image" -> {
                rf.set(cx - u * 0.9f, cy - u * 0.75f, cx + u * 0.9f, cy + u * 0.75f)
                c.drawRoundRect(rf, u * 0.2f, u * 0.2f, p)
                c.drawCircle(cx - u * 0.4f, cy - u * 0.3f, u * 0.14f, p)
                path.reset()
                path.moveTo(cx - u * 0.75f, cy + u * 0.6f)
                path.lineTo(cx - u * 0.15f, cy - u * 0.1f)
                path.lineTo(cx + u * 0.3f, cy + u * 0.35f)
                path.lineTo(cx + u * 0.5f, cy + u * 0.15f)
                path.lineTo(cx + u * 0.75f, cy + u * 0.6f)
                c.drawPath(path, p)
            }
            "plus" -> {
                c.drawLine(cx - u * 0.7f, cy, cx + u * 0.7f, cy, p)
                c.drawLine(cx, cy - u * 0.7f, cx, cy + u * 0.7f, p)
            }
            "textA" -> {
                c.drawLine(cx - u * 0.62f, cy + u * 0.8f, cx, cy - u * 0.85f, p)
                c.drawLine(cx + u * 0.62f, cy + u * 0.8f, cx, cy - u * 0.85f, p)
                c.drawLine(cx - u * 0.38f, cy + u * 0.25f, cx + u * 0.38f, cy + u * 0.25f, p)
            }
        }
        // вернуть «обычное» состояние кисти
        p.style = Paint.Style.FILL
    }

    private fun chevron(c: Canvas, cx: Float, cy: Float, u: Float, angle: Float, p: Paint) {
        c.save()
        c.rotate(angle, cx, cy)
        path.reset()
        path.moveTo(cx + u * 0.4f, cy - u * 0.8f)
        path.lineTo(cx - u * 0.4f, cy)
        path.lineTo(cx + u * 0.4f, cy + u * 0.8f)
        c.drawPath(path, p)
        c.restore()
    }

    private fun star(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
        path.reset()
        path.moveTo(cx, cy - r)
        path.quadTo(cx, cy, cx + r, cy)
        path.quadTo(cx, cy, cx, cy + r)
        path.quadTo(cx, cy, cx - r, cy)
        path.quadTo(cx, cy, cx, cy - r)
        path.close()
        c.drawPath(path, p)
    }
}

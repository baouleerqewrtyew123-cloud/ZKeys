package com.zkeys.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max

/** Контейнер, переносящий дочерние View по строкам (для «пилюль»). */
class FlowLayout(ctx: Context, private val hgap: Int, private val vgap: Int) : ViewGroup(ctx) {
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec) - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineH = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v.visibility == GONE) continue
            v.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            val w = v.measuredWidth
            val h = v.measuredHeight
            if (x > 0 && x + w > maxW) {
                x = 0
                y += lineH + vgap
                lineH = 0
            }
            x += w + hgap
            lineH = max(lineH, h)
        }
        val total = y + lineH + paddingTop + paddingBottom
        setMeasuredDimension(MeasureSpec.getSize(wSpec), total)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineH = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v.visibility == GONE) continue
            val w = v.measuredWidth
            val h = v.measuredHeight
            if (x > 0 && x + w > maxW) {
                x = 0
                y += lineH + vgap
                lineH = 0
            }
            v.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + w, paddingTop + y + h)
            x += w + hgap
            lineH = max(lineH, h)
        }
    }
}

class Pill(
    val text: String,
    val active: Boolean = false,
    val onClick: () -> Unit,
    val onLong: (() -> Boolean)? = null
)

class Section(val title: String?, val pills: List<Pill>)

object Panels {
    private fun dp(c: Context, v: Float) = (v * c.resources.displayMetrics.density).toInt()

    fun pillView(ctx: Context, t: Theme, p: Pill): TextView {
        val tv = TextView(ctx)
        tv.text = p.text
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        tv.maxLines = 1
        tv.ellipsize = android.text.TextUtils.TruncateAt.END
        tv.gravity = Gravity.CENTER
        tv.setPadding(dp(ctx, 14f), dp(ctx, 8f), dp(ctx, 14f), dp(ctx, 8f))
        val bg = GradientDrawable()
        bg.cornerRadius = dp(ctx, 100f).toFloat()
        if (p.active) {
            bg.setColor(t.color("accent"))
            tv.setTextColor(contrastOn(t.color("accent")))
        } else {
            bg.setColor(t.color("pillBg"))
            tv.setTextColor(t.color("pillText"))
        }
        tv.background = bg
        tv.setOnClickListener { p.onClick() }
        val lg = p.onLong
        if (lg != null) tv.setOnLongClickListener { lg() }
        tv.maxWidth = dp(ctx, 300f)
        return tv
    }

    private fun contrastOn(c: Int): Int {
        val l = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
        return if (l > 0.6) Color.BLACK else Color.WHITE
    }

    private fun flow(ctx: Context, pills: List<Pill>, t: Theme): FlowLayout {
        val f = FlowLayout(ctx, dp(ctx, 6f), dp(ctx, 6f))
        for (p in pills) f.addView(pillView(ctx, t, p))
        return f
    }

    /** Универсальная панель: шапка из пилюль + секции с заголовками. */
    fun build(ctx: Context, t: Theme, header: List<Pill>, sections: List<Section>): View {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(ctx, 10f), dp(ctx, 8f), dp(ctx, 10f), dp(ctx, 4f))
        root.addView(flow(ctx, header, t))
        val sv = ScrollView(ctx)
        sv.isVerticalScrollBarEnabled = false
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        for (s in sections) {
            if (s.title != null) {
                val tv = TextView(ctx)
                tv.text = s.title
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                tv.setTextColor(t.color("hintText"))
                tv.setPadding(dp(ctx, 4f), dp(ctx, 12f), 0, dp(ctx, 6f))
                body.addView(tv)
            } else {
                body.addView(View(ctx), LinearLayout.LayoutParams(1, dp(ctx, 8f)))
            }
            body.addView(flow(ctx, s.pills, t))
        }
        body.setPadding(0, 0, 0, dp(ctx, 12f))
        sv.addView(body)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    class Tile(val icon: String, val label: String, val active: Boolean = false, val onClick: () -> Unit)

    private class TileView(ctx: Context, val tile: Tile, val t: Theme) : View(ctx) {
        private val bgP = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ico = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val d = ctx.resources.displayMetrics.density
        private val rect = RectF()
        override fun onDraw(c: Canvas) {
            val on = tile.active
            bgP.color = if (on) t.color("accent") else t.color("pillBg")
            rect.set(d * 2, d * 2, width - d * 2, height - d * 2)
            c.drawRoundRect(rect, d * 14, d * 14, bgP)
            val fg = if (on) contrastOn(t.color("accent")) else t.color("pillText")
            ico.color = fg
            Icons.draw(c, tile.icon, width / 2f, height * 0.38f, d * 22, ico, tile.icon == "sparkle")
            tx.color = fg
            tx.textSize = d * 11.5f
            c.drawText(tile.label, width / 2f, height * 0.80f, tx)
        }
    }

    /** Меню-«лаунчер» клавиатуры: плитки 4 в ряд с иконками, как в Яндекс.Клавиатуре. */
    fun menu(ctx: Context, t: Theme, title: String, tiles: List<Tile>, onBack: () -> Unit): View {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(ctx, 8f), dp(ctx, 6f), dp(ctx, 8f), dp(ctx, 2f))
        val head = TextView(ctx)
        head.text = "‹   $title"
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        head.setTextColor(t.color("keyText"))
        head.setPadding(dp(ctx, 8f), dp(ctx, 4f), dp(ctx, 8f), dp(ctx, 8f))
        head.setOnClickListener { onBack() }
        root.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val sv = ScrollView(ctx)
        sv.isVerticalScrollBarEnabled = false
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        var i = 0
        while (i < tiles.size) {
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            for (j in 0 until 4) {
                val tile = tiles.getOrNull(i + j)
                if (tile != null) {
                    val v = TileView(ctx, tile, t)
                    v.setOnClickListener { tile.onClick() }
                    row.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 66f), 1f))
                } else {
                    row.addView(View(ctx), LinearLayout.LayoutParams(0, dp(ctx, 66f), 1f))
                }
            }
            body.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            i += 4
        }
        sv.addView(body)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }
}

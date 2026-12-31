package com.zkeys.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.max

/** Три визуальных стиля интерфейса — как в GlassAlarm. */
enum class UiStyle(val title: String, val desc: String, val preset: String) {
    MINIMAL(
        "Minimal",
        "Глубокий тёмный интерфейс, строгие карточки и яркий акцент.",
        "Minimal"
    ),
    LIQUID(
        "Liquid Glass",
        "Тёмное жидкое стекло: светящиеся сферы, блики и тонкие обводки.",
        "Liquid Glass"
    ),
    FROSTED(
        "Frosted Glass",
        "Светлое молочное стекло, пастельные сферы и мягкая глубина.",
        "Frosted Glass"
    );

    companion object {
        fun from(v: Int): UiStyle = entries[v.coerceIn(0, entries.size - 1)]
        fun fromKey(k: String?): UiStyle = entries.firstOrNull { it.name.equals(k, true) } ?: LIQUID
    }
}

/** Цветовые токены текущего стиля. */
data class UiPalette(
    val style: UiStyle,
    val isLight: Boolean,
    val bgTop: Int,
    val bgBottom: Int,
    val orbA: Int,
    val orbB: Int,
    val orbC: Int,
    val orbAlpha: Float,
    val cardTop: Int,
    val cardBottom: Int,
    val glossTop: Int,
    val glossBottom: Int,
    val borderStrong: Int,
    val borderMid: Int,
    val borderSoft: Int,
    val solidCard: Int,
    val text: Int,
    val dim: Int,
    val faint: Int,
    val accent: Int,
    val accent2: Int,
    val onAccent: Int,
    val tile: Int,
    val chipBg: Int,
    val chipActive: Int,
    val chipActiveText: Int,
    val field: Int,
    val fieldBorder: Int,
    val divider: Int,
    val iconBg: Int,
    val iconFg: Int,
    val dialogBg: Int,
    val toggleOff: Int,
    val toggleOffLine: Int,
    val toggleOn: Int,
    val thumbOn: Int,
    val thumbOff: Int,
) {
    val cardAvg: Int get() = blendColors(cardTop, cardBottom, 0.5f)
}

private fun withAlpha(color: Int, a: Float): Int =
    Color.argb((a.coerceIn(0f, 1f) * 255f).toInt(), Color.red(color), Color.green(color), Color.blue(color))

fun blendColors(c1: Int, c2: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    return Color.argb(
        (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * k).toInt(),
        (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt(),
        (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt(),
        (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
    )
}

object GlassUi {
    const val WHITE = 0xFFFFFFFF.toInt()

    fun dpf(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density
    fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density).toInt()
    fun alpha(color: Int, a: Float): Int = withAlpha(color, a)

    fun palette(style: UiStyle, accentOverride: Int = 0, glassLevel: Int = 1): UiPalette {
        var base = paletteBase(style)
        val lv = glassLevel.coerceIn(0, 2)
        if (lv != 1 && style != UiStyle.MINIMAL) {
            val orbK = when (lv) { 0 -> 0.55f; 2 -> 1.4f; else -> 1f }
            val aK = when (lv) { 0 -> 0.72f; 2 -> 1.18f; else -> 1f }
            base = base.copy(
                orbAlpha = (base.orbAlpha * orbK).coerceAtMost(0.95f),
                cardTop = withAlpha(base.cardTop, Color.alpha(base.cardTop) / 255f * aK),
                cardBottom = withAlpha(base.cardBottom, Color.alpha(base.cardBottom) / 255f * aK),
                glossTop = withAlpha(base.glossTop, Color.alpha(base.glossTop) / 255f * aK),
                borderStrong = withAlpha(base.borderStrong, Color.alpha(base.borderStrong) / 255f * aK),
                borderMid = withAlpha(base.borderMid, Color.alpha(base.borderMid) / 255f * aK)
            )
        }
        if (Color.alpha(accentOverride) == 0) return base
        val acc = accentOverride or 0xFF000000.toInt()
        val acc2 = blendColors(acc, WHITE, if (base.isLight) 0.22f else 0.30f)
        val lum = (0.299f * Color.red(acc) + 0.587f * Color.green(acc) + 0.114f * Color.blue(acc)) / 255f
        val onAcc = if (lum > 0.62f) 0xFF0A0A14.toInt() else WHITE
        val iconFg = if (base.isLight) acc else blendColors(acc, WHITE, 0.38f)
        val iconAlpha = when (style) {
            UiStyle.MINIMAL -> 0.20f
            UiStyle.LIQUID -> 0.30f
            UiStyle.FROSTED -> 0.15f
        }
        return base.copy(
            accent = acc,
            accent2 = acc2,
            onAccent = onAcc,
            chipActive = acc,
            chipActiveText = onAcc,
            toggleOn = acc,
            thumbOn = onAcc,
            iconBg = withAlpha(acc, iconAlpha),
            iconFg = iconFg
        )
    }

    private fun paletteBase(style: UiStyle): UiPalette = when (style) {
        UiStyle.MINIMAL -> UiPalette(
            style = style, isLight = false,
            bgTop = 0xFF0C0C11.toInt(), bgBottom = 0xFF060609.toInt(),
            orbA = 0xFFFF3B5C.toInt(), orbB = 0xFF5B6CFF.toInt(), orbC = 0xFF8B5CF6.toInt(),
            orbAlpha = 0.14f,
            cardTop = 0xFF181820.toInt(), cardBottom = 0xFF111117.toInt(),
            glossTop = withAlpha(WHITE, 0.05f), glossBottom = withAlpha(WHITE, 0f),
            borderStrong = withAlpha(WHITE, 0.22f), borderMid = withAlpha(WHITE, 0.09f),
            borderSoft = withAlpha(WHITE, 0.03f),
            solidCard = 0xFF14141B.toInt(),
            text = 0xFFF7F8FC.toInt(), dim = 0xFFA9AFC4.toInt(), faint = 0xFF6F758B.toInt(),
            accent = 0xFFFF4D6D.toInt(), accent2 = 0xFFFF8A9A.toInt(), onAccent = WHITE,
            tile = withAlpha(WHITE, 0.055f), chipBg = withAlpha(WHITE, 0.07f),
            chipActive = 0xFFFF4D6D.toInt(), chipActiveText = WHITE,
            field = withAlpha(WHITE, 0.06f), fieldBorder = withAlpha(WHITE, 0.11f),
            divider = withAlpha(WHITE, 0.08f),
            iconBg = withAlpha(0xFFFF4D6D.toInt(), 0.16f), iconFg = 0xFFFF7A90.toInt(),
            dialogBg = 0xFF121219.toInt(),
            toggleOff = 0xFF282834.toInt(), toggleOffLine = 0xFF4B4B5C.toInt(),
            toggleOn = 0xFFFF4D6D.toInt(), thumbOn = WHITE, thumbOff = 0xFF8B8B9C.toInt(),
        )
        UiStyle.LIQUID -> UiPalette(
            style = style, isLight = false,
            bgTop = 0xFF070A16.toInt(), bgBottom = 0xFF04050B.toInt(),
            orbA = 0xFF5B6CFF.toInt(), orbB = 0xFF7DD3FC.toInt(), orbC = 0xFF8B5CF6.toInt(),
            orbAlpha = 0.46f,
            cardTop = withAlpha(0xFFB9CAFF.toInt(), 0.17f),
            cardBottom = withAlpha(0xFF9FB4FF.toInt(), 0.055f),
            glossTop = withAlpha(WHITE, 0.20f), glossBottom = withAlpha(WHITE, 0f),
            borderStrong = withAlpha(WHITE, 0.58f), borderMid = withAlpha(WHITE, 0.20f),
            borderSoft = withAlpha(WHITE, 0.06f),
            solidCard = 0xFF10152A.toInt(),
            text = 0xFFF8FAFF.toInt(), dim = 0xFFC6D0E8.toInt(), faint = 0xFF8D99B8.toInt(),
            accent = 0xFFA5B4FF.toInt(), accent2 = 0xFF7DD3FC.toInt(), onAccent = 0xFF0A0A1A.toInt(),
            tile = withAlpha(WHITE, 0.09f), chipBg = withAlpha(WHITE, 0.10f),
            chipActive = 0xFFA5B4FF.toInt(), chipActiveText = 0xFF0A0A1A.toInt(),
            field = withAlpha(WHITE, 0.07f), fieldBorder = withAlpha(WHITE, 0.16f),
            divider = withAlpha(WHITE, 0.08f),
            iconBg = withAlpha(0xFFA5B4FF.toInt(), 0.26f), iconFg = 0xFFF8FAFF.toInt(),
            dialogBg = 0xFF10152A.toInt(),
            toggleOff = withAlpha(WHITE, 0.12f), toggleOffLine = withAlpha(WHITE, 0.32f),
            toggleOn = 0xFFA5B4FF.toInt(), thumbOn = 0xFF0A0A1A.toInt(), thumbOff = 0xFFC4CEEA.toInt(),
        )
        UiStyle.FROSTED -> UiPalette(
            style = style, isLight = true,
            bgTop = 0xFFF3F6FD.toInt(), bgBottom = 0xFFDCE4F4.toInt(),
            orbA = 0xFF8FA8FF.toInt(), orbB = 0xFFA5B4FC.toInt(), orbC = 0xFFC4B5FD.toInt(),
            orbAlpha = 0.62f,
            cardTop = withAlpha(WHITE, 0.82f), cardBottom = withAlpha(WHITE, 0.46f),
            glossTop = withAlpha(WHITE, 0.70f), glossBottom = withAlpha(WHITE, 0f),
            borderStrong = withAlpha(WHITE, 0.98f), borderMid = withAlpha(WHITE, 0.72f),
            borderSoft = withAlpha(WHITE, 0.28f),
            solidCard = 0xFFF7F9FF.toInt(),
            text = 0xFF0F1320.toInt(), dim = 0xFF4B556B.toInt(), faint = 0xFF8792A8.toInt(),
            accent = 0xFF4F5BD5.toInt(), accent2 = 0xFF3B82F6.toInt(), onAccent = WHITE,
            tile = withAlpha(WHITE, 0.55f), chipBg = withAlpha(WHITE, 0.60f),
            chipActive = 0xFF4F5BD5.toInt(), chipActiveText = WHITE,
            field = withAlpha(WHITE, 0.66f), fieldBorder = withAlpha(WHITE, 0.92f),
            divider = withAlpha(0xFF0F1320.toInt(), 0.08f),
            iconBg = withAlpha(0xFF4F5BD5.toInt(), 0.14f), iconFg = 0xFF3B48C2.toInt(),
            dialogBg = 0xFFF8FAFF.toInt(),
            toggleOff = 0xFFDCE3F2.toInt(), toggleOffLine = 0x554B556B,
            toggleOn = 0xFF4F5BD5.toInt(), thumbOn = WHITE, thumbOff = WHITE,
        )
    }

    fun card(ctx: Context, pal: UiPalette, radiusDp: Float = 24f, solid: Int = 0): Drawable =
        GlassCardDrawable(pal, ctx.resources.displayMetrics.density, radiusDp, solid)

    fun pill(ctx: Context, pal: UiPalette, solid: Int = 0): Drawable =
        GlassCardDrawable(pal, ctx.resources.displayMetrics.density, 100f, solid)

    fun backdrop(pal: UiPalette, img: Bitmap?): Drawable = GlassBackdropDrawable(pal, img)

    fun accent(ctx: Context, pal: UiPalette, radiusDp: Float = 20f): Drawable =
        AccentDrawable(pal, ctx.resources.displayMetrics.density, radiusDp)

    fun strokeDrawable(ctx: Context, fill: Int, stroke: Int, radiusDp: Float, strokeDp: Float = 1f): Drawable =
        StrokeRoundDrawable(fill, stroke, ctx.resources.displayMetrics.density, radiusDp, strokeDp)
}

/** Стеклянная карточка: вертикальный градиент, верхний блик и светящийся обод. */
class GlassCardDrawable(
    private val pal: UiPalette,
    private val density: Float,
    private val radiusDp: Float = 24f,
    private val solid: Int = 0
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onBoundsChange(bounds: Rect) {
        val d = density
        r.set(bounds.left + 0.6f * d, bounds.top + 0.6f * d, bounds.right - 0.6f * d, bounds.bottom - 0.6f * d)
        val rad = radiusDp * d
        if (solid != 0) {
            fill.shader = null
            fill.color = solid
        } else {
            fill.shader = LinearGradient(
                r.left, r.top, r.left, r.bottom,
                pal.cardTop, pal.cardBottom, Shader.TileMode.CLAMP
            )
        }
        gloss.shader = LinearGradient(
            r.left, r.top, r.left, r.top + r.height() * 0.55f,
            pal.glossTop, pal.glossBottom, Shader.TileMode.CLAMP
        )
        border.style = Paint.Style.STROKE
        border.strokeWidth = 1f * d
        border.shader = LinearGradient(
            r.left, r.top, r.right, r.bottom,
            intArrayOf(pal.borderStrong, pal.borderMid, pal.borderSoft),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        spark.style = Paint.Style.STROKE
        spark.strokeWidth = 1.1f * d
        spark.strokeCap = Paint.Cap.ROUND
        spark.shader = LinearGradient(
            r.left + rad, r.top, r.left + r.width() * 0.62f, r.top,
            withAlpha(GlassUi.WHITE, if (pal.isLight) 0f else 0.55f), withAlpha(GlassUi.WHITE, 0f),
            Shader.TileMode.CLAMP
        )
        fill.alpha = 255
        gloss.alpha = 255
        border.alpha = 255
    }

    override fun draw(c: Canvas) {
        val rad = radiusDp * density
        c.drawRoundRect(r, rad, rad, fill)
        c.drawRoundRect(r, rad, rad, gloss)
        c.drawRoundRect(r, rad, rad, border)
        if (!pal.isLight) {
            c.drawLine(r.left + rad, r.top + 0.5f * density, r.left + r.width() * 0.6f, r.top + 0.5f * density, spark)
        }
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        gloss.alpha = alpha
        border.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Фон приложения: градиент, светящиеся сферы (как в GlassAlarm) и опциональное фото. */
class GlassBackdropDrawable(
    private val pal: UiPalette,
    private val img: Bitmap?
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val scrim = Paint()
    private val src = Rect()
    private val orbs = ArrayList<Orb>()

    private class Orb(val cx: Float, val cy: Float, val rad: Float, val paint: Paint)

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        fill.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(), bounds.left.toFloat(), bounds.bottom.toFloat(),
            pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP
        )
        orbs.clear()
        val m = max(w, h)
        val defs = arrayOf(
            floatArrayOf(0.10f, 0.10f, 0.72f, 0f),
            floatArrayOf(0.96f, 0.36f, 0.68f, 1f),
            floatArrayOf(0.22f, 0.88f, 0.62f, 2f)
        )
        val colors = intArrayOf(pal.orbA, pal.orbB, pal.orbC)
        val strength = if (img != null) pal.orbAlpha * 0.45f else pal.orbAlpha
        for (d in defs) {
            val color = colors[d[3].toInt()]
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val cx = bounds.left + d[0] * w
            val cy = bounds.top + d[1] * h
            val rad = max(d[2] * m, 1f)
            p.shader = RadialGradient(
                cx, cy, rad,
                intArrayOf(withAlpha(color, strength), withAlpha(color, strength * 0.45f), withAlpha(color, 0f)),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            orbs.add(Orb(cx, cy, rad, p))
        }
        val sc = if (pal.isLight) 0.62f else 0.78f
        scrim.color = withAlpha(pal.bgBottom, sc)
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        c.drawRect(b, fill)
        for (o in orbs) c.drawCircle(o.cx, o.cy, o.rad, o.paint)
        val im = img ?: return
        val scale = max(b.width().toFloat() / im.width, b.height().toFloat() / im.height)
        val sw = (b.width() / scale).toInt().coerceAtMost(im.width)
        val sh = (b.height() / scale).toInt().coerceAtMost(im.height)
        if (sw <= 0 || sh <= 0) return
        val l = (im.width - sw) / 2
        val tp = (im.height - sh) / 2
        src.set(l, tp, l + sw, tp + sh)
        c.drawBitmap(im, src, b, imgPaint)
        c.drawRect(b, scrim)
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Акцентная заливка (кнопки, FAB, активные элементы): градиент + блик + обод. */
class AccentDrawable(
    private val pal: UiPalette,
    private val density: Float,
    private val radiusDp: Float
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onBoundsChange(bounds: Rect) {
        r.set(bounds)
        fill.shader = LinearGradient(
            r.left, r.top, r.right, r.bottom,
            pal.accent, pal.accent2, Shader.TileMode.CLAMP
        )
        gloss.shader = LinearGradient(
            r.left, r.top, r.left, r.top + r.height() * 0.6f,
            withAlpha(GlassUi.WHITE, 0.32f), withAlpha(GlassUi.WHITE, 0f), Shader.TileMode.CLAMP
        )
        border.style = Paint.Style.STROKE
        border.strokeWidth = 0.9f * density
        border.color = withAlpha(GlassUi.WHITE, 0.45f)
    }

    override fun draw(c: Canvas) {
        val rad = radiusDp * density
        c.drawRoundRect(r, rad, rad, fill)
        c.drawRoundRect(r, rad, rad, gloss)
        c.drawRoundRect(r, rad, rad, border)
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        gloss.alpha = alpha
        border.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Простая скруглённая плашка с заливкой и обводкой (поля, чипы, превью). */
class StrokeRoundDrawable(
    private val fillColor: Int,
    private val strokeColor: Int,
    private val density: Float,
    private val radiusDp: Float,
    private val strokeDp: Float
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    init {
        fill.color = fillColor
        border.style = Paint.Style.STROKE
        border.strokeWidth = strokeDp * density
        border.color = strokeColor
    }

    override fun onBoundsChange(bounds: Rect) {
        r.set(bounds.left + border.strokeWidth / 2f, bounds.top + border.strokeWidth / 2f,
            bounds.right - border.strokeWidth / 2f, bounds.bottom - border.strokeWidth / 2f)
    }

    override fun draw(c: Canvas) {
        val rad = radiusDp * density
        c.drawRoundRect(r, rad, rad, fill)
        c.drawRoundRect(r, rad, rad, border)
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        border.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

package com.zkeys.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import org.json.JSONObject
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class Theme(val v: HashMap<String, Any> = HashMap()) {
    fun num(id: String): Float = ((v[id] ?: Schema.byId.getValue(id).def) as Number).toFloat()
    fun color(id: String): Int = (v[id] ?: Schema.byId.getValue(id).def) as Int
    fun bool(id: String): Boolean = (v[id] ?: Schema.byId.getValue(id).def) as Boolean
    fun choice(id: String): Int = (v[id] ?: Schema.byId.getValue(id).def) as Int
    fun put(id: String, value: Any) { v[id] = value }
    fun copy() = Theme(HashMap(v))

    fun toJson(): String {
        val o = JSONObject()
        for (p in Schema.theme) {
            when (p.kind) {
                Kind.NUM -> o.put(p.id, num(p.id).toDouble())
                Kind.COLOR -> o.put(p.id, color(p.id))
                Kind.BOOL -> o.put(p.id, bool(p.id))
                Kind.CHOICE -> o.put(p.id, choice(p.id))
            }
        }
        return o.toString()
    }

    companion object {
        fun fromJson(s: String): Theme {
            val t = Theme()
            try {
                val o = JSONObject(s)
                for (p in Schema.theme) {
                    if (!o.has(p.id)) continue
                    when (p.kind) {
                        Kind.NUM -> t.v[p.id] = o.getDouble(p.id).toFloat()
                        Kind.COLOR -> t.v[p.id] = o.getInt(p.id)
                        Kind.BOOL -> t.v[p.id] = o.getBoolean(p.id)
                        Kind.CHOICE -> t.v[p.id] = o.getInt(p.id)
                    }
                }
            } catch (e: Exception) {
            }
            return t
        }
    }
}

object Fonts {
    private var customCache: Typeface? = null
    private var customStamp = -1L

    fun customFile(ctx: Context) = File(ctx.filesDir, "font.ttf")

    private fun custom(ctx: Context): Typeface? {
        val f = customFile(ctx)
        if (!f.exists()) return null
        if (customCache == null || customStamp != f.lastModified()) {
            customCache = try { Typeface.createFromFile(f) } catch (e: Throwable) { null }
            customStamp = f.lastModified()
        }
        return customCache
    }

    fun make(ctx: Context, i: Int, weight: Int, italic: Boolean): Typeface {
        var base: Typeface = when (i) {
            1 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            2 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            3 -> Typeface.SERIF
            4 -> Typeface.MONOSPACE
            5 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            6 -> Typeface.create("sans-serif", Typeface.BOLD)
            7 -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            8 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
            9 -> Typeface.create("cursive", Typeface.NORMAL)
            10 -> Typeface.create("casual", Typeface.NORMAL)
            11 -> Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)
            Schema.FONT_CUSTOM -> custom(ctx) ?: Typeface.create("sans-serif", Typeface.NORMAL)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
        if (weight > 0 && Build.VERSION.SDK_INT >= 28) {
            base = Typeface.create(base, weight, italic)
        } else if (italic) {
            base = Typeface.create(base, Typeface.ITALIC)
        }
        return base
    }
}

object Presets {
    private fun t(vararg p: Pair<String, Any>): Theme {
        val th = Theme()
        for ((k, v) in p) th.v[k] = if (v is Long) v.toInt() else v
        return th
    }

    val list: List<Pair<String, Theme>> = listOf(
        "Minimal" to t(),

        "Frosted Glass" to t(
            "bgStart" to 0xE6F3F6FD, "bgEnd" to 0xE6DCE4F4, "bgAngle" to 90f,
            "keyBg" to 0xCCFFFFFF, "keyBgPressed" to 0xFFFFFFFF,
            "specialBg" to 0x99FFFFFF, "specialBgPressed" to 0xE6FFFFFF,
            "actionBg" to 0xFF4F5BD5, "actionBgPressed" to 0xFF6B78E8, "actionText" to 0xFFFFFFFF,
            "keyText" to 0xFF0F1320, "specialText" to 0xFF3B4257, "hintText" to 0xFF8792A8,
            "border" to 0xB3FFFFFF, "borderW" to 1f, "accent" to 0xFF4F5BD5,
            "glass" to true, "glassBlur" to 60f, "glassGloss" to 55f, "glassRim" to 85f,
            "radius" to 16f, "shadow" to 1, "shadowColor" to 0x261B2A4A,
            "pressScale" to 1.07f, "keyGap" to 4f, "rowGap" to 6f, "bgDim" to 15f,
            "popupBg" to 0xF2FFFFFF, "popupText" to 0xFF0F1320,
            "pillBg" to 0x99FFFFFF, "pillText" to 0xFF0F1320
        ),

        "Минимал светлая" to t(
            "bgStart" to 0xFFF2F2F5, "bgEnd" to 0xFFF2F2F5,
            "keyBgPressed" to 0x22000000, "specialBgPressed" to 0x22000000,
            "actionBg" to 0x18000000, "actionBgPressed" to 0x33000000,
            "keyText" to 0xFF1C1C1E, "specialText" to 0xFF3A3A3C, "actionText" to 0xFF000000,
            "hintText" to 0xFF8E8E93, "border" to 0x22000000,
            "popupBg" to 0xFFFFFFFF, "popupText" to 0xFF000000, "shadowColor" to 0x33000000,
            "pillBg" to 0x14000000, "pillText" to 0xFF1C1C1E
        ),

        "AMOLED" to t(
            "bgStart" to 0xFF000000, "bgEnd" to 0xFF000000,
            "keyBg" to 0xFF0D0D0D, "keyBgPressed" to 0xFF2A2A2A,
            "specialBg" to 0xFF161616, "specialBgPressed" to 0xFF2E2E2E,
            "actionBg" to 0xFF3D3D3D, "actionBgPressed" to 0xFF5A5A5A,
            "radius" to 10f, "popupBg" to 0xFF1C1C1C
        ),

        "Заливка тёмная" to t(
            "bgStart" to 0xFF1B1B1F, "bgEnd" to 0xFF1B1B1F,
            "keyBg" to 0xFF2B2B30, "keyBgPressed" to 0xFF3E3E45,
            "specialBg" to 0xFF232328, "specialBgPressed" to 0xFF3A3A40,
            "actionBg" to 0xFF8AB4F8, "actionBgPressed" to 0xFFA8C7FA, "actionText" to 0xFF0B1B33,
            "accent" to 0xFF8AB4F8, "radius" to 10f, "shadow" to 1f
        ),

        "Янтарь" to t(
            "bgStart" to 0xFF1A0F00, "bgEnd" to 0xFF3A2200, "bgAngle" to 90f,
            "keyBg" to 0xFF2A1A06, "keyBgPressed" to 0xFF4A3010,
            "specialBg" to 0xFF221406, "specialBgPressed" to 0xFF4A3010,
            "actionBg" to 0xFFFFB300, "actionBgPressed" to 0xFFFFCC4D, "actionText" to 0xFF1A0F00,
            "keyText" to 0xFFFFC95C, "specialText" to 0xFFFFB300, "hintText" to 0xFFB48A2E,
            "border" to 0x55FFB300, "borderW" to 0.75f, "accent" to 0xFFFFB300,
            "popupBg" to 0xFF3A2200, "popupText" to 0xFFFFC95C,
            "pillBg" to 0x33FFB300, "pillText" to 0xFFFFC95C, "radius" to 14f
        ),

        "Градиент" to t(
            "bgStart" to 0xFF4A00E0, "bgEnd" to 0xFF8E2DE2, "bgAngle" to 135f,
            "keyBg" to 0x33FFFFFF, "keyBgPressed" to 0x66FFFFFF,
            "specialBg" to 0x1FFFFFFF, "specialBgPressed" to 0x55FFFFFF,
            "actionBg" to 0xFFFFFFFF, "actionBgPressed" to 0xCCFFFFFF, "actionText" to 0xFF4A00E0,
            "keyText" to 0xFFFFFFFF, "specialText" to 0xFFFFFFFF, "hintText" to 0xB3FFFFFF,
            "border" to 0x00FFFFFF, "accent" to 0xFFFFFFFF,
            "popupBg" to 0xFFFFFFFF, "popupText" to 0xFF4A00E0,
            "pillBg" to 0x33FFFFFF, "pillText" to 0xFFFFFFFF, "radius" to 14f
        ),

        "Закат" to t(
            "bgStart" to 0xFFFF512F, "bgEnd" to 0xFFDD2476, "bgAngle" to 120f,
            "keyBg" to 0x33FFFFFF, "keyBgPressed" to 0x66FFFFFF,
            "specialBg" to 0x1FFFFFFF, "specialBgPressed" to 0x55FFFFFF,
            "actionBg" to 0xFFFFFFFF, "actionBgPressed" to 0xCCFFFFFF, "actionText" to 0xFFDD2476,
            "keyText" to 0xFFFFFFFF, "specialText" to 0xFFFFFFFF, "hintText" to 0xB3FFFFFF,
            "border" to 0x00FFFFFF, "accent" to 0xFFFFFFFF,
            "popupBg" to 0xFFFFFFFF, "popupText" to 0xFFDD2476,
            "pillBg" to 0x33FFFFFF, "pillText" to 0xFFFFFFFF, "radius" to 14f
        ),

        "Океан" to t(
            "bgStart" to 0xFF0F2027, "bgEnd" to 0xFF2C5364, "bgAngle" to 90f,
            "keyBg" to 0x26FFFFFF, "keyBgPressed" to 0x55FFFFFF,
            "specialBg" to 0x14FFFFFF, "specialBgPressed" to 0x44FFFFFF,
            "actionBg" to 0xFF4FD1C5, "actionBgPressed" to 0xFF7CE3DA, "actionText" to 0xFF06201E,
            "keyText" to 0xFFE6F7FF, "specialText" to 0xFFBFE6F5, "accent" to 0xFF4FD1C5,
            "radius" to 14f
        ),

        "Liquid Glass" to t(
            "bgStart" to 0xCC070A16, "bgEnd" to 0xCC04050B, "bgAngle" to 90f,
            "keyBg" to 0x38FFFFFF, "keyBgPressed" to 0x66FFFFFF,
            "specialBg" to 0x24FFFFFF, "specialBgPressed" to 0x55FFFFFF,
            "actionBg" to 0xFF5B6CFF, "actionBgPressed" to 0xFF7B8AFF, "actionText" to 0xFFFFFFFF,
            "keyText" to 0xFFF8FAFF, "specialText" to 0xFFC6D0E8, "hintText" to 0xFF8D99B8,
            "border" to 0x66FFFFFF, "borderW" to 1f, "accent" to 0xFFA5B4FF,
            "glass" to true, "glassBlur" to 60f, "glassGloss" to 55f, "glassRim" to 75f,
            "radius" to 16f, "shadow" to 1, "shadowColor" to 0x33000000,
            "pressScale" to 1.08f, "keyGap" to 4f, "rowGap" to 6f, "bgDim" to 35f,
            "popupBg" to 0xF210152A, "popupText" to 0xFFF8FAFF,
            "pillBg" to 0x33FFFFFF, "pillText" to 0xFFF8FAFF
        ),

        "Liquid Glass светлый" to t(
            "bgStart" to 0xB3F4F7FB, "bgEnd" to 0xB3DDE5F0, "bgAngle" to 90f,
            "keyBg" to 0x80FFFFFF, "keyBgPressed" to 0xCCFFFFFF,
            "specialBg" to 0x55FFFFFF, "specialBgPressed" to 0xAAFFFFFF,
            "actionBg" to 0xFF4F5BD5, "actionBgPressed" to 0xFF6B78E8, "actionText" to 0xFFFFFFFF,
            "keyText" to 0xFF111111, "specialText" to 0xFF222222, "hintText" to 0xFF6B7280,
            "border" to 0x99FFFFFF, "borderW" to 0.8f, "accent" to 0xFF4F5BD5,
            "glass" to true, "glassBlur" to 60f, "glassGloss" to 55f, "glassRim" to 70f,
            "radius" to 14f, "shadow" to 1, "shadowColor" to 0x22000000,
            "pressScale" to 1.08f, "keyGap" to 4f, "rowGap" to 6f,
            "popupBg" to 0xF2FFFFFF, "popupText" to 0xFF111111,
            "pillBg" to 0x66FFFFFF, "pillText" to 0xFF111111
        ),

        "Неон" to t(
            "bgStart" to 0xFF0A0014, "bgEnd" to 0xFF0A0014,
            "keyBg" to 0xFF14002B, "keyBgPressed" to 0xFF2A0055,
            "specialBg" to 0xFF10001F, "specialBgPressed" to 0xFF2A0055,
            "actionBg" to 0xFFFF00E5, "actionBgPressed" to 0xFFFF66F0, "actionText" to 0xFF0A0014,
            "keyText" to 0xFF00F0FF, "specialText" to 0xFFFF00E5, "hintText" to 0xFF7A3DA8,
            "border" to 0xFFFF00E5, "borderW" to 1f, "accent" to 0xFF00F0FF,
            "radius" to 8f, "popupBg" to 0xFF14002B, "popupText" to 0xFF00F0FF,
            "pillBg" to 0x33FF00E5, "pillText" to 0xFF00F0FF
        ),

        "Зимняя ночь (снег)" to t(
            "bgStart" to 0xFF0A0F1E, "bgEnd" to 0xFF111A33, "bgAngle" to 90f,
            "keyText" to 0xFFFFFFFF, "specialText" to 0xFFDDE6FF, "accent" to 0xFF7FA6FF,
            "actionBg" to 0x337FA6FF, "pillBg" to 0x22FFFFFF,
            "snow" to true, "snowCount" to 90f, "snowSize" to 2.4f, "snowTwinkle" to true,
            "letterCase" to 1
        ),

        "Пилюли" to t(
            "bgStart" to 0xFF1B1B1F, "bgEnd" to 0xFF1B1B1F,
            "keyBg" to 0xFF2B2B30, "keyBgPressed" to 0xFF4A4A52,
            "specialBg" to 0xFF232328, "specialBgPressed" to 0xFF4A4A52,
            "actionBg" to 0xFFD97757, "actionBgPressed" to 0xFFE8946F, "actionText" to 0xFF1B1B1F,
            "radius" to 42f, "keyGap" to 4f, "rowGap" to 7f
        )
    )
}

/** Фон клавиатуры: градиент + (необязательно) картинка с затемнением. */
class ThemeBg(private val t: Theme, private val img: Bitmap?) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ip = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dim = Paint()
    private val src = Rect()

    override fun onBoundsChange(b: Rect) {
        val a = Math.toRadians(t.num("bgAngle").toDouble())
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val dx = (cos(a) * b.width() / 2).toFloat()
        val dy = (sin(a) * b.height() / 2).toFloat()
        p.shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, t.color("bgStart"), t.color("bgEnd"), Shader.TileMode.CLAMP)
        dim.color = Color.argb((t.num("bgDim") / 100f * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        c.drawRect(b, p)
        val im = img ?: return
        val scale = max(b.width().toFloat() / im.width, b.height().toFloat() / im.height)
        val sw = (b.width() / scale).toInt().coerceAtMost(im.width)
        val sh = (b.height() / scale).toInt().coerceAtMost(im.height)
        val l = (im.width - sw) / 2
        val tp = (im.height - sh) / 2
        src.set(l, tp, l + sw, tp + sh)
        c.drawBitmap(im, src, b, ip)
        c.drawRect(b, dim)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

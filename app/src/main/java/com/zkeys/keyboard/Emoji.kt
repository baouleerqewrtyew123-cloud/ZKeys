package com.zkeys.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/** База эмодзи: assets/emoji.tsv (группа, эмодзи, русское имя, слова для поиска). */
object EmojiData {
    class Item(val e: String, val name: String, val search: String)

    val groupIcons = listOf("😀", "👋", "🐶", "🍔", "🚗", "⚽", "💡", "🔣", "🏁")
    val groupNames = listOf("Смайлы", "Люди", "Природа", "Еда", "Транспорт", "Активности", "Предметы", "Символы", "Флаги")
    private val order = intArrayOf(0, 1, 3, 4, 5, 6, 7, 8, 9)

    private var groups: Array<List<Item>>? = null
    private var all: List<Item> = emptyList()
    private val glyph = HashMap<String, Boolean>()
    private val paint = Paint()

    @Synchronized
    fun load(ctx: Context): Array<List<Item>> {
        groups?.let { return it }
        val tmp = Array(order.size) { ArrayList<Item>() }
        val flat = ArrayList<Item>()
        try {
            ctx.assets.open("emoji.tsv").bufferedReader().useLines { seq ->
                seq.forEach { line ->
                    val p = line.split("\t")
                    if (p.size >= 4) {
                        val gi = order.indexOf(p[0].toIntOrNull() ?: -1)
                        if (gi >= 0 && has(p[1])) {
                            val it = Item(p[1], p[2], p[3])
                            tmp[gi].add(it)
                            flat.add(it)
                        }
                    }
                }
            }
        } catch (e: Exception) {
        }
        all = flat
        val g = Array<List<Item>>(order.size) { tmp[it] }
        groups = g
        return g
    }

    /** Эмодзи, которых нет в шрифте телефона, не показываем (иначе будут квадратики). */
    private fun has(e: String): Boolean = glyph.getOrPut(e) { paint.hasGlyph(e) }

    fun search(ctx: Context, q: String, limit: Int = 60): List<Item> {
        load(ctx)
        val toks = q.lowercase().trim().split(" ").filter { it.isNotEmpty() }
        if (toks.isEmpty()) return emptyList()
        val first = ArrayList<Item>()
        val rest = ArrayList<Item>()
        for (it in all) {
            if (toks.all { t -> it.search.contains(t) }) {
                if (it.name.startsWith(toks[0])) first.add(it) else rest.add(it)
            }
            if (first.size + rest.size >= limit * 3) break
        }
        return (first + rest).take(limit)
    }
}

/** Каомодзи по категориям. */
object Kaomoji {
    private fun l(s: String) = s.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    val cats: List<Pair<String, List<String>>> = listOf(
        "Радость" to l("""
(^_^)
(＾▽＾)
(≧▽≦)
(*^‿^*)
(◕‿◕)
ヽ(•‿•)ノ
(｡◕‿◕｡)
٩(◕‿◕)۶
(•̀ᴗ•́)و
(^o^)/
＼(^o^)／
(＾ω＾)
(´▽`ʃ♡ƪ)
o(≧▽≦)o
(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧
♪(´▽｀)
(*≧ω≦)
"""),
        "Любовь" to l("""
(♡´▽`♡)
(´ε｀ )♡
(◍•ᴗ•◍)❤
(*´∀`*)♡
(✿ ♡‿♡)
♡( ◡‿◡ )
(｡♥‿♥｡)
(♥ω♥*)
( ˘ ³˘)♥
(´∩｡• ᵕ •｡∩`)
ʕ•ᴥ•ʔ♡
(づ｡◕‿‿◕｡)づ
(っ˘з(˘⌣˘ )
(*＾3＾)/～♡
"""),
        "Грусть" to l("""
(╥﹏╥)
(T_T)
(；_；)
(ಥ﹏ಥ)
(︶︹︺)
(._.)
(つ﹏<)･ﾟ｡
(｡•́︿•̀｡)
(◞‸◟)
(´；ω；`)
。゜゜(´Ｏ`) ゜゜。
(ノ_<。)
(ㅠ﹏ㅠ)
orz
"""),
        "Злость" to l("""
(╬ಠ益ಠ)
(ಠ_ಠ)
(¬_¬)
(`ε´)
(ʘᗩʘ')
ヽ(`Д´)ﾉ
(ノಠ益ಠ)ノ彡┻━┻
(╯°□°）╯︵ ┻━┻
┬─┬ノ( º _ ºノ)
(＃`Д´)
(‡▼益▼)
٩(╬ʘ益ʘ╬)۶
(ꐦ ಠ皿ಠ )
"""),
        "Удивление" to l("""
(°o°)
(⊙_⊙)
(⊙﹏⊙)
Σ(ﾟДﾟ)
(O_O)
(ﾟﾛﾟ)
w(ﾟДﾟ)w
(°ロ°)☝
(☉_☉)
∑(O_O;)
(*_*)
(°△°|||)
"""),
        "Приветы" to l("""
(^_^)/
ヾ(＾∇＾)
(* ^ ω ^)
(｡･∀･)ﾉﾞ
(ﾉ´ з `)ノ
ヾ(•ω•`)o
(^-^)ノ~~
bye bye (^_^)/~
(｡◕‿◕｡)ﾉ
(•ᴗ•)ノ
"""),
        "Шрагг" to l("""
¯\_(ツ)_/¯
¯\(°_o)/¯
┐(´д｀)┌
┐('～`；)┌
(︶ω︶)
ʅ(°ω°)ʃ
( ͡° ͜ʖ ͡°)
(͠≖ ͜ʖ͠≖)👌
( •_•)>⌐■-■
(⌐■_■)
ಠ_ಠ
ლ(ಠ_ಠლ)
(¬‿¬)
"""),
        "Животные" to l("""
ʕ•ᴥ•ʔ
ʕ•́ᴥ•̀ʔ
(=^･ω･^=)
(=①ω①=)
=＾● ⋏ ●＾=
(◕ᴥ◕ʋ)
U・ᴥ・U
(∪｡∪)｡｡｡zzZ
(ΦωΦ)
/ᐠ｡ꞈ｡ᐟ\
ฅ^•ﻌ•^ฅ
(ᵔᴥᵔ)
୧(˵ ͡° ͜ʖ ͡°˵)୨
>°)))彡
<(")
"""),
        "Действия" to l("""
(｡•̀ᴗ-)✧
(｀･ω･´)ゞ
(ง •̀_•́)ง
ᕙ(⇀‸↼‶)ᕗ
ᕦ(ò_óˇ)ᕤ
(ノ°∀°)ノ⌒･*:.｡. .｡.:*･゜ﾟ･*☆
(づ￣ ³￣)づ
(っ◔◡◔)っ
( ´ ▽ ` )b
d(^_^)b
(´-ω-`)
(-_-)zzz
(～﹃～)~zZ
☆*:.｡.o(≧▽≦)o.｡.:*☆
(☞ﾟヮﾟ)☞
☜(ﾟヮﾟ☜)
"""),
        "Стыд" to l("""
(⁄ ⁄>⁄ ▽ ⁄<⁄ ⁄)
(〃▽〃)
(*/ω＼)
(//∇//)
(๑•́ ₃ •̀๑)
(⊃｡•́‿•̀｡)⊃
(*ﾉωﾉ)
(´,,•ω•,,)♡
(｡ﾉω＼｡)
"""),
        "Символы" to l("""
★ ☆ ✦ ✧ ✪ ✯
♥ ♡ ❤ ❣ ♠ ♣ ♦
→ ← ↑ ↓ ↔ ↕ ⇒ ⇐
✓ ✔ ✗ ✘ ☑ ☒
• ◦ ● ○ ◆ ◇ ■ □
« » “ ” „ ‹ ›
© ® ™ № § ¶ †
± × ÷ ≈ ≠ ≤ ≥ ∞ √
€ £ ¥ ₽ ¢ ₴ ₸
♪ ♫ ☀ ☁ ☂ ☃ ☎ ✉
""").flatMap { it.split(" ") }.filter { it.isNotEmpty() }
    )
}

/** Панель эмодзи/каомодзи: [ABC] [Поиск] [😀|(^_^)] [⌫], вкладки категорий, сетка. */
object EmojiPanel {
    private fun dp(c: Context, v: Float) = (v * c.resources.displayMetrics.density).toInt()

    class Callbacks(
        val onPick: (String) -> Unit,
        val onBack: () -> Unit,
        val onSearch: () -> Unit,
        val onDelete: () -> Unit
    )

    private fun bg(c: Context, color: Int, r: Float = 100f) = GradientDrawable().also {
        it.cornerRadius = dp(c, r).toFloat()
        it.setColor(color)
    }

    private class IconBtn(ctx: Context, val icon: String, val color: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: android.graphics.Canvas) {
            p.color = color
            Icons.draw(c, icon, width / 2f, height / 2f, height * 0.42f, p)
        }
    }

    fun build(ctx: Context, t: Theme, recents: List<String>, cb: Callbacks): View {
        val groups = EmojiData.load(ctx)
        val handler = Handler(Looper.getMainLooper())
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(ctx, 8f), dp(ctx, 6f), dp(ctx, 8f), dp(ctx, 2f))

        var kaoMode = false
        val items = ArrayList<String>()
        val grid = GridView(ctx)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = GradientDrawable().also { it.setColor(Color.TRANSPARENT) }
        grid.isVerticalScrollBarEnabled = false
        val adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int) = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val tv = (convertView as? TextView) ?: TextView(ctx).also {
                    it.gravity = Gravity.CENTER
                    it.maxLines = 1
                    it.layoutParams = android.widget.AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 44f))
                }
                if (kaoMode) {
                    kaoStyle(tv)
                } else {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                    tv.setTextColor(Color.BLACK)
                    tv.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                }
                tv.text = items[position]
                if (kaoMode) tv.setTextColor(t.color("keyText"))
                return tv
            }

            private fun kaoStyle(tv: TextView) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                tv.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_SP)
            }
        }
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, pos, _ -> if (pos in items.indices) cb.onPick(items[pos]) }

        val tabs = LinearLayout(ctx)
        tabs.orientation = LinearLayout.HORIZONTAL
        var sel = 0

        fun fill(i: Int) {
            items.clear()
            if (kaoMode) {
                grid.numColumns = 3
                items.addAll(Kaomoji.cats[i].second)
            } else {
                grid.numColumns = 8
                val rec = recents
                if (i == 0 && rec.isNotEmpty()) {
                    items.addAll(rec)
                } else {
                    val gi = if (rec.isNotEmpty()) i - 1 else i
                    if (gi in groups.indices) {
                        for (e in groups[gi]) items.add(e.e)
                    }
                }
            }
            adapter.notifyDataSetChanged()
            grid.setSelection(0)
        }

        var rebuildTabs: () -> Unit = {}
        fun select(i: Int) {
            sel = i
            for (j in 0 until tabs.childCount) {
                tabs.getChildAt(j).background = bg(ctx, if (j == i) t.color("accent") else t.color("pillBg"))
            }
            fill(i)
        }
        rebuildTabs = {
            tabs.removeAllViews()
            val labels = ArrayList<String>()
            if (kaoMode) {
                for (c in Kaomoji.cats) labels.add(c.first)
            } else {
                if (recents.isNotEmpty()) labels.add("🕘")
                labels.addAll(EmojiData.groupIcons)
            }
            for ((i, lb) in labels.withIndex()) {
                val v = TextView(ctx)
                v.text = lb
                v.gravity = Gravity.CENTER
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (kaoMode) 13f else 17f)
                v.setTextColor(if (kaoMode) t.color("pillText") else Color.BLACK)
                v.setPadding(dp(ctx, 12f), dp(ctx, 5f), dp(ctx, 12f), dp(ctx, 5f))
                v.setOnClickListener { select(i) }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.rightMargin = dp(ctx, 6f)
                tabs.addView(v, lp)
            }
            select(0)
        }

        // верхняя строка
        val top = LinearLayout(ctx)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        fun pill(text: String, onClick: () -> Unit): TextView {
            val v = TextView(ctx)
            v.text = text
            v.gravity = Gravity.CENTER
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            v.setTextColor(t.color("pillText"))
            v.setPadding(dp(ctx, 12f), dp(ctx, 7f), dp(ctx, 12f), dp(ctx, 7f))
            v.background = bg(ctx, t.color("pillBg"))
            v.setOnClickListener { onClick() }
            return v
        }
        val wrap = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        top.addView(pill("ABC") { cb.onBack() }, wrap)
        val search = pill("🔍  Поиск эмодзи") { cb.onSearch() }
        search.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        search.setTextColor(t.color("hintText"))
        top.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(ctx, 6f); rightMargin = dp(ctx, 6f)
        })
        val modeBtn = pill("(^_^)") {}
        modeBtn.setOnClickListener {
            kaoMode = !kaoMode
            modeBtn.text = if (kaoMode) "😀" else "(^_^)"
            search.visibility = if (kaoMode) View.INVISIBLE else View.VISIBLE
            rebuildTabs()
        }
        top.addView(modeBtn, wrap)
        val del = IconBtn(ctx, "del", t.color("keyText"))
        del.background = bg(ctx, t.color("pillBg"))
        var rep: Runnable? = null
        del.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cb.onDelete()
                    val r = object : Runnable {
                        override fun run() {
                            cb.onDelete()
                            handler.postDelayed(this, 60)
                        }
                    }
                    rep = r
                    handler.postDelayed(r, 380)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    rep?.let { handler.removeCallbacks(it) }
                    rep = null
                }
            }
            true
        }
        top.addView(del, LinearLayout.LayoutParams(dp(ctx, 44f), dp(ctx, 34f)).apply { leftMargin = dp(ctx, 6f) })
        root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val hs = HorizontalScrollView(ctx)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(tabs)
        root.addView(hs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(ctx, 6f); bottomMargin = dp(ctx, 4f)
        })
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        rebuildTabs()
        return root
    }
}

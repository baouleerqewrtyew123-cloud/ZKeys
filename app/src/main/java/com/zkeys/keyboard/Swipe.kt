package com.zkeys.keyboard

import android.content.Context
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

/** Словари для свайп-ввода: assets/words_<lang>.txt, слова по убыванию частоты. */
object Words {
    private val cache = HashMap<String, Array<String>>()

    fun langCode(id: String): String = when (id) {
        "ru", "ru_abc" -> "ru"
        "uk" -> "uk"
        "de" -> "de"
        "fr" -> "fr"
        "es" -> "es"
        "tr" -> "tr"
        else -> "en"
    }

    @Synchronized
    fun get(ctx: Context, code: String): Array<String> {
        cache[code]?.let { return it }
        val out = ArrayList<String>(30000)
        try {
            ctx.assets.open("words_$code.txt").bufferedReader().useLines { s -> s.forEach { if (it.isNotEmpty()) out.add(it) } }
        } catch (e: Exception) {
        }
        val arr = out.toTypedArray()
        cache[code] = arr
        return arr
    }
}

/**
 * Распознавание свайпа: сравниваем нарисованную линию с «идеальной» линией слова через центры клавиш.
 * Метрика — симметричная Chamfer-дистанция + штраф за нарушенный порядок букв + априор по частоте.
 */
object SwipeDecoder {
    private const val M = 32

    private fun resample(xs: FloatArray, ys: FloatArray, n: Int, outX: FloatArray, outY: FloatArray): Float {
        var len = 0f
        for (i in 1 until n) len += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        if (n < 2 || len <= 0f) {
            for (i in 0 until M) { outX[i] = xs[0]; outY[i] = ys[0] }
            return 0f
        }
        val step = len / (M - 1)
        outX[0] = xs[0]; outY[0] = ys[0]
        var acc = 0f
        var k = 1
        var seg = 1
        var px = xs[0]
        var py = ys[0]
        while (k < M - 1 && seg < n) {
            val d = hypot(xs[seg] - px, ys[seg] - py)
            if (acc + d >= step) {
                val t = (step - acc) / d
                px += (xs[seg] - px) * t
                py += (ys[seg] - py) * t
                outX[k] = px; outY[k] = py
                k++
                acc = 0f
            } else {
                acc += d
                px = xs[seg]; py = ys[seg]
                seg++
            }
        }
        while (k < M) { outX[k] = xs[n - 1]; outY[k] = ys[n - 1]; k++ }
        return len
    }

    private fun distToPoly(x: Float, y: Float, qx: FloatArray, qy: FloatArray): Float {
        var best = Float.MAX_VALUE
        for (i in 0 until M - 1) {
            val ax = qx[i]; val ay = qy[i]
            val dx = qx[i + 1] - ax; val dy = qy[i + 1] - ay
            val l2 = dx * dx + dy * dy
            var t = if (l2 > 0f) ((x - ax) * dx + (y - ay) * dy) / l2 else 0f
            if (t < 0f) t = 0f else if (t > 1f) t = 1f
            val d = hypot(x - (ax + dx * t), y - (ay + dy * t))
            if (d < best) best = d
        }
        return best
    }

    /**
     * @param centers буква -> центр клавиши (px), keyW — ширина клавиши, extra — личные слова пользователя.
     * @return до 5 слов, лучшее первым.
     */
    fun decode(
        words: Array<String>, extra: List<String>, centers: Map<Char, FloatArray>,
        keyW: Float, xs: FloatArray, ys: FloatArray, n: Int
    ): List<String> {
        if (n < 3 || centers.isEmpty() || keyW <= 0f) return emptyList()
        val px = FloatArray(M); val py = FloatArray(M)
        val pathLen = resample(xs, ys, n, px, py)
        if (pathLen < keyW * 0.8f) return emptyList()
        val sx = xs[0]; val sy = ys[0]; val ex = xs[n - 1]; val ey = ys[n - 1]

        class Cand(val w: String, val score: Float)
        val top = ArrayList<Cand>()
        val qx = FloatArray(M); val qy = FloatArray(M)
        val lx = FloatArray(24); val ly = FloatArray(24)
        val total = words.size + extra.size
        val ratioN = ln(1f + total)

        fun consider(w: String, rank: Int) {
            if (w.length < 2 || w.length > 20) return
            // ломаная слова по центрам клавиш, подряд идущие дубли схлопываем
            var m = 0
            var prev: FloatArray? = null
            for (ch in w) {
                val c = centers[ch] ?: centers[baseChar(ch)] ?: return
                if (c === prev) continue
                if (m >= 24) return
                lx[m] = c[0]; ly[m] = c[1]; m++
                prev = c
            }
            if (m < 2) return
            if (hypot(lx[0] - sx, ly[0] - sy) > keyW * 1.7f) return
            if (hypot(lx[m - 1] - ex, ly[m - 1] - ey) > keyW * 1.9f) return
            val wl = resample(lx, ly, m, qx, qy)
            if (pathLen < wl * 0.45f || pathLen > wl * 2.8f + keyW * 2f) return
            var d1 = 0f
            var d2 = 0f
            for (i in 0 until M) {
                d1 += distToPoly(px[i], py[i], qx, qy)
                d2 += distToPoly(qx[i], qy[i], px, py)
            }
            var score = (d1 + d2) / (2f * M) / keyW
            // порядок букв: ближайшая точка пути для каждой буквы должна идти по возрастанию
            var last = -1
            var bad = 0
            for (j in 0 until m) {
                var bi = 0
                var bd = Float.MAX_VALUE
                for (i in 0 until M) {
                    val dd = abs(px[i] - lx[j]) + abs(py[i] - ly[j])
                    if (dd < bd) { bd = dd; bi = i }
                }
                if (bi + 1 < last) bad++
                if (bi > last) last = bi
            }
            score += bad * 0.35f
            score += 0.55f * ln(1f + rank) / ratioN
            if (top.size < 5 || score < top[top.size - 1].score) {
                top.add(Cand(w, score))
                top.sortBy { it.score }
                while (top.size > 5) top.removeAt(top.size - 1)
            }
        }

        for (i in extra.indices) consider(extra[i], 0)
        for (i in words.indices) consider(words[i], i + 1)
        val seen = HashSet<String>()
        val res = ArrayList<String>()
        for (c in top) if (seen.add(c.w)) res.add(c.w)
        return res
    }

    private fun baseChar(c: Char): Char = when (c) {
        'ё' -> 'е'
        'ъ' -> 'ь'
        else -> c
    }
}

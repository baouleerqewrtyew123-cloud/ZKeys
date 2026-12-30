package com.zkeys.keyboard.spatial

import com.zkeys.keyboard.Key
import com.zkeys.keyboard.T_CHAR
import com.zkeys.keyboard.T_SPACER
import kotlin.math.exp
import kotlin.math.max

/** Точка касания в координатах клавиатуры (px). */
data class TouchPoint(val x: Float, val y: Float)

/** Центр буквенной клавиши. */
data class KeyCenter(val ch: Char, val x: Float, val y: Float)

/**
 * Геометрия текущей раскладки для «умного» ввода.
 *
 * Хранит центры букв, средний шаг клавиш и заранее посчитанные веса соседства.
 * Вес соседства — гауссова функция от расстояния между центрами клавиш:
 * чем ближе клавиши, тем дешевле заменить одну букву на другую при исправлении опечатки.
 */
class KeyboardModel(
    val keys: List<KeyCenter>,
    val pitchX: Float,
    val pitchY: Float
) {
    private val byChar: Map<Char, KeyCenter> = keys.associateBy { it.ch }
    private val neighborMap: Map<Char, List<Pair<Char, Float>>> = buildNeighbors()

    private fun buildNeighbors(): Map<Char, List<Pair<Char, Float>>> {
        val out = HashMap<Char, MutableList<Pair<Char, Float>>>(keys.size)
        val sigma = 0.78f
        val px = max(pitchX, 1f)
        val py = max(pitchY, 1f)
        for (a in keys) {
            val list = ArrayList<Pair<Char, Float>>(8)
            for (b in keys) {
                if (a.ch == b.ch) continue
                val dx = (a.x - b.x) / px
                val dy = (a.y - b.y) / py
                val d2 = dx * dx + dy * dy
                if (d2 > 3.2f) continue
                val w = exp(-d2 / (2f * sigma * sigma))
                if (w > 0.05f) list.add(b.ch to w)
            }
            list.sortByDescending { it.second }
            if (list.size > 6) list.subList(6, list.size).clear()
            out[a.ch] = list
        }
        return out
    }

    fun center(ch: Char): KeyCenter? = byChar[ch.lowercaseChar()]

    /** Ближайшие клавиши для буквы: (буква, вес 0..1), самые близкие первыми. */
    fun neighborsOf(ch: Char): List<Pair<Char, Float>> = neighborMap[ch.lowercaseChar()] ?: emptyList()

    /** Вес соседства двух букв; 1 — одна и та же буква, 0 — не соседи. */
    fun neighborWeight(a: Char, b: Char): Float {
        val x = a.lowercaseChar()
        val y = b.lowercaseChar()
        if (x == y) return 1f
        return neighborMap[x]?.firstOrNull { it.first == y }?.second ?: 0f
    }

    /**
     * Стоимость замены буквы a на b для взвешенного расстояния Дамерау–Левенштейна.
     * Соседние клавиши стоят дешевле (0.55–0.95), далёкие — 1.0.
     */
    fun substitutionCost(a: Char, b: Char): Double {
        val x = a.lowercaseChar()
        val y = b.lowercaseChar()
        if (x == y) return 0.0
        val w = neighborWeight(x, y)
        return if (w > 0f) 1.0 - 0.45 * w else 1.0
    }
}

/**
 * Пространственная коррекция касаний (fat-finger protection).
 *
 * 1. Взвешенное расстояние от точки касания до центров соседних клавиш.
 * 2. Несколько ближайших букв с весами — их получает движок подсказок,
 *    чтобы учитывать не только точную букву, но и соседние.
 * 3. Динамический хитбокс: самая вероятная следующая буква получает
 *    чуть больший радиус и бонус к весу.
 */
object SpatialKeyCorrection {

    /** Сигма гауссова ядра в единицах шага клавиш. */
    private const val SIGMA = 0.62f
    private const val MAX_RADIUS = 1.9f
    private const val EXPECTED_BOOST = 1.28f
    private const val EXPECTED_SIGMA = 1.22f
    private const val OVERRIDE_RATIO = 1.12f

    /**
     * Выбирает клавишу под пальцем с учётом расстояния до центров.
     *
     * Служебные клавиши (пробел, Backspace, Enter и т.д.) работают по обычному
     * прямоугольному хитбоксу — их нельзя «перетянуть» соседней буквой.
     * Для буквенных клавиш побеждает не та, в чей прямоугольник попал палец,
     * а та, чей центр ближе по взвешенной метрике; при этом точная клавиша
     * имеет небольшой приоритет (гистерезис), чтобы не было дрожания на границе.
     */
    fun resolve(
        x: Float,
        y: Float,
        rows: List<List<Key>>,
        model: KeyboardModel,
        expectedChar: Char?,
        density: Float
    ): Key? {
        var exact: Key? = null
        for (row in rows) {
            for (k in row) {
                if (k.type == T_SPACER) continue
                if (x >= k.hitL && x < k.hitR && y >= k.hitT && y < k.hitB) {
                    if (k.type != T_CHAR) return k
                    if (exact == null) exact = k
                }
            }
        }
        // Пунктуация и многобуквенные клавиши не участвуют в пространственной коррекции.
        if (exact != null && (exact.text.length != 1 || !exact.text[0].isLetter())) return exact

        val px = max(model.pitchX, 1f)
        val py = max(model.pitchY, 1f)
        val exp = expectedChar?.lowercaseChar()

        var bestKey: Key? = null
        var bestScore = 0.0
        var exactScore = 0.0

        for (row in rows) {
            for (k in row) {
                if (k.type != T_CHAR || k.text.length != 1 || !k.text[0].isLetter()) continue
                val dx = (x - k.rect.centerX()) / px
                val dy = (y - k.rect.centerY()) / py
                val d2 = dx * dx + dy * dy
                if (d2 > MAX_RADIUS * MAX_RADIUS) continue

                val expected = exp != null && k.text[0].lowercaseChar() == exp
                val sigma = SIGMA * if (expected) EXPECTED_SIGMA else 1f
                var score = exp(-d2 / (2f * sigma * sigma)).toDouble()
                if (expected) score *= EXPECTED_BOOST
                if (k === exact) exactScore = score
                if (score > bestScore) {
                    bestScore = score
                    bestKey = k
                }
            }
        }

        if (exact != null) {
            // Соседняя клавиша перебивает точную только при заметном преимуществе.
            if (bestKey != null && bestKey !== exact && bestScore > exactScore * OVERRIDE_RATIO) return bestKey
            return exact
        }
        return if (bestKey != null && bestScore > 0.08) bestKey else null
    }

    /**
     * Возвращает несколько ближайших букв с весами (0..1) для точки касания.
     * Используется движком подсказок: например, при касании около «е» и «н»
     * в кандидаты попадут оба варианта, но «е» получит вес 1.0, а «н» — меньше.
     */
    fun neighborLetters(
        x: Float,
        y: Float,
        rows: List<List<Key>>,
        model: KeyboardModel,
        limit: Int = 5
    ): List<Pair<Char, Float>> {
        if (limit <= 0) return emptyList()
        val px = max(model.pitchX, 1f)
        val py = max(model.pitchY, 1f)
        val scores = HashMap<Char, Double>()
        for (row in rows) {
            for (k in row) {
                if (k.type != T_CHAR || k.text.length != 1 || !k.text[0].isLetter()) continue
                val dx = (x - k.rect.centerX()) / px
                val dy = (y - k.rect.centerY()) / py
                val d2 = dx * dx + dy * dy
                if (d2 > MAX_RADIUS * MAX_RADIUS) continue
                val s = exp(-d2 / (2f * SIGMA * SIGMA)).toDouble()
                val ch = k.text[0].lowercaseChar()
                if (s > (scores[ch] ?: 0.0)) scores[ch] = s
            }
        }
        if (scores.isEmpty()) return emptyList()
        val maxS = scores.values.maxOrNull() ?: 1.0
        if (maxS <= 0.0) return emptyList()
        return scores.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key to (it.value / maxS).toFloat() }
    }
}

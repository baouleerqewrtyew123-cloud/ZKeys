package com.zkeys.keyboard.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Быстрое исправление опечаток по идее SymSpell:
 * индекс удалений (deletion index) + проверка взвешенным расстоянием
 * Дамерау–Левенштейна.
 *
 * В отличие от классического SymSpell, стоимость замены буквы зависит от
 * расстояния между клавишами на текущей раскладке: промах на соседнюю клавишу
 * считается дешевле, чем замена на далёкую букву.
 *
 * Индекс строится по удалениям на 1 символ (для экономии памяти на телефоне),
 * а запрос может генерировать удаления до 2 символов. Этого достаточно для
 * подавляющего большинства опечаток; точная проверка всё равно идёт по
 * взвешенному расстоянию.
 */
class SymSpell {

    private val index = HashMap<String, MutableList<String>>()
    private var built = false

    /** Индексируем не весь словарь, а самые частые слова — так индекс меньше и быстрее. */
    private val maxIndexWords = 25000

    @Synchronized
    fun build(words: List<Pair<String, Double>>) {
        index.clear()
        val sorted = words.sortedByDescending { it.second }.take(maxIndexWords)
        for ((w, _) in sorted) {
            if (w.length < 2) continue
            index.getOrPut(w) { ArrayList(1) }.add(w)
            for (d in deletes1(w)) {
                val list = index.getOrPut(d) { ArrayList(2) }
                if (list.size < 8) list.add(w)
            }
        }
        built = true
    }

    @Synchronized
    fun clear() {
        index.clear()
        built = false
    }

    /**
     * Ищет слова, близкие к query.
     *
     * @param maxDist максимальное взвешенное расстояние (1.0 для коротких слов, 2.0 для длинных)
     * @param weightOf вес слова в словаре (обычно ln(1 + частота))
     * @param cost функция взвешенного расстояния между строками
     */
    fun lookup(
        query: String,
        maxDist: Double,
        limit: Int,
        weightOf: (String) -> Double,
        cost: (String, String) -> Double
    ): List<Pair<String, Double>> {
        if (!built || query.isEmpty() || limit <= 0) return emptyList()

        val candidates = HashSet<String>()
        index[query]?.let { candidates.addAll(it) }

        // Удаления запроса до maxDist (целая часть, но не больше 2).
        val qDeletes = HashSet<String>()
        qDeletes.add(query)
        var frontier = listOf(query)
        val steps = maxDist.toInt().coerceIn(1, 2)
        repeat(steps) {
            val next = ArrayList<String>()
            for (s in frontier) {
                for (d in deletes1(s)) {
                    if (qDeletes.add(d)) next.add(d)
                }
            }
            frontier = next
        }
        for (d in qDeletes) index[d]?.let { candidates.addAll(it) }

        val out = ArrayList<Pair<String, Double>>()
        for (w in candidates) {
            if (abs(w.length - query.length) > 2) continue
            val d = cost(query, w)
            if (d <= maxDist + 0.001) {
                val score = weightOf(w) * exp(-d * 1.15)
                out.add(w to score)
            }
        }
        out.sortByDescending { it.second }
        return out.take(limit)
    }

    private fun deletes1(s: String): List<String> {
        if (s.length < 2) return emptyList()
        val out = ArrayList<String>(s.length)
        for (i in s.indices) {
            out.add(s.substring(0, i) + s.substring(i + 1))
        }
        return out
    }

    companion object {
        /**
         * Взвешенное расстояние Дамерау–Левенштейна (OSA):
         * вставка/удаление — 1.0, транспозиция — 0.8, замена — subCost(a, b).
         */
        fun weightedOsa(a: String, b: String, subCost: (Char, Char) -> Double): Double {
            val n = a.length
            val m = b.length
            if (n == 0) return m.toDouble()
            if (m == 0) return n.toDouble()
            val d = Array(n + 1) { DoubleArray(m + 1) }
            for (i in 0..n) d[i][0] = i.toDouble()
            for (j in 0..m) d[0][j] = j.toDouble()
            for (i in 1..n) {
                for (j in 1..m) {
                    val c = if (a[i - 1] == b[j - 1]) 0.0 else subCost(a[i - 1], b[j - 1])
                    var v = min(d[i - 1][j] + 1.0, d[i][j - 1] + 1.0)
                    v = min(v, d[i - 1][j - 1] + c)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                        v = min(v, d[i - 2][j - 2] + 0.8)
                    }
                    d[i][j] = v
                }
            }
            return d[n][m]
        }
    }
}

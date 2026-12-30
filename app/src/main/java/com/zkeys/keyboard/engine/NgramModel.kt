package com.zkeys.keyboard.engine

/**
 * Локальная модель N-грамм (биграммы и триграммы) в памяти.
 *
 * Для каждой пары/тройки слов хранится не больше [maxPerKey] самых частых
 * продолжений — этого достаточно для панели из 3 подсказок, а памяти уходит мало.
 */
class NgramModel {

    private val bigrams = HashMap<String, MutableList<Pair<String, Int>>>()
    private val trigrams = HashMap<String, MutableList<Pair<String, Int>>>()
    private val maxPerKey = 8

    @Synchronized
    fun clear() {
        bigrams.clear()
        trigrams.clear()
    }

    @Synchronized
    fun loadBigram(w1: String, w2: String, freq: Int) {
        add(bigrams, w1, w2, freq)
    }

    @Synchronized
    fun loadTrigram(w1: String, w2: String, w3: String, freq: Int) {
        add(trigrams, "$w1 $w2", w3, freq)
    }

    private fun add(map: HashMap<String, MutableList<Pair<String, Int>>>, key: String, word: String, freq: Int) {
        if (key.isEmpty() || word.isEmpty() || freq <= 0) return
        val list = map.getOrPut(key) { ArrayList(maxPerKey) }
        val idx = list.indexOfFirst { it.first == word }
        if (idx >= 0) {
            list[idx] = word to (list[idx].second + freq)
        } else {
            list.add(word to freq)
        }
        list.sortByDescending { it.second }
        if (list.size > maxPerKey) list.removeAt(list.size - 1)
    }

    @Synchronized
    fun predictBigram(prev: String): List<Pair<String, Int>> =
        bigrams[prev]?.toList() ?: emptyList()

    @Synchronized
    fun predictTrigram(prev2: String, prev1: String): List<Pair<String, Int>> =
        trigrams["$prev2 $prev1"]?.toList() ?: emptyList()

    @Synchronized
    fun bigramFreq(prev: String, word: String): Int =
        bigrams[prev]?.firstOrNull { it.first == word }?.second ?: 0

    @Synchronized
    fun trigramFreq(prev2: String, prev1: String, word: String): Int =
        trigrams["$prev2 $prev1"]?.firstOrNull { it.first == word }?.second ?: 0

    @Synchronized
    fun learnBigram(prev: String, word: String, delta: Int) {
        add(bigrams, prev, word, delta)
    }

    @Synchronized
    fun learnTrigram(prev2: String, prev1: String, word: String, delta: Int) {
        add(trigrams, "$prev2 $prev1", word, delta)
    }
}

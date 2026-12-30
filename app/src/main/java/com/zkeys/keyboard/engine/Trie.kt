package com.zkeys.keyboard.engine

import java.util.PriorityQueue

/**
 * Префиксное дерево слов с весами.
 *
 * Для каждого узла хранится максимальный вес в поддереве (maxWeight).
 * Благодаря этому поиск top-K продолжений идёт «best-first» и не обходит
 * всё поддерево целиком: для словаря 30–60 тыс. слов ответ занимает доли миллисекунды.
 */
class Trie {

    private class Node {
        val children = HashMap<Char, Node>(4)
        var word: String? = null
        var weight: Double = 0.0
        var maxWeight: Double = 0.0
    }

    private class QueueItem(val node: Node?, val word: String?, val weight: Double)

    private val root = Node()

    var size: Int = 0
        private set

    @Synchronized
    fun clear() {
        root.children.clear()
        root.word = null
        root.weight = 0.0
        root.maxWeight = 0.0
        size = 0
    }

    /** Вставляет слово (в нижнем регистре) или обновляет его вес. */
    @Synchronized
    fun insert(word: String, weight: Double) {
        if (word.isEmpty()) return
        var n = root
        if (weight > n.maxWeight) n.maxWeight = weight
        for (ch in word) {
            n = n.children.getOrPut(ch) { Node() }
            if (weight > n.maxWeight) n.maxWeight = weight
        }
        if (n.word == null) size++
        n.word = word
        n.weight = weight
    }

    /** Увеличивает вес уже существующего слова (самообучение). */
    @Synchronized
    fun addWeight(word: String, delta: Double) {
        if (word.isEmpty() || delta <= 0.0) return
        var n = root
        val path = ArrayList<Node>(word.length + 1)
        path.add(n)
        for (ch in word) {
            n = n.children[ch] ?: return
            path.add(n)
        }
        if (n.word == null) return
        n.weight += delta
        for (i in path.indices.reversed()) {
            val node = path[i]
            var m = if (node.word != null) node.weight else 0.0
            for (c in node.children.values) if (c.maxWeight > m) m = c.maxWeight
            node.maxWeight = m
        }
    }

    @Synchronized
    fun contains(word: String): Boolean {
        if (word.isEmpty()) return false
        var n = root
        for (ch in word) n = n.children[ch] ?: return false
        return n.word != null
    }

    @Synchronized
    fun weight(word: String): Double {
        if (word.isEmpty()) return 0.0
        var n = root
        for (ch in word) n = n.children[ch] ?: return 0.0
        return if (n.word != null) n.weight else 0.0
    }

    /**
     * Top-K слов, начинающихся с prefix, по убыванию веса.
     * Возвращает пары (слово, вес).
     */
    @Synchronized
    fun completions(prefix: String, limit: Int): List<Pair<String, Double>> {
        if (limit <= 0) return emptyList()
        var n = root
        for (ch in prefix) n = n.children[ch] ?: return emptyList()

        val out = ArrayList<Pair<String, Double>>(limit)
        val pq = PriorityQueue<QueueItem>(compareByDescending { it.weight })
        pq.add(QueueItem(n, null, n.maxWeight))

        while (pq.isNotEmpty() && out.size < limit) {
            val item = pq.poll()
            val w = item.word
            if (w != null) {
                out.add(w to item.weight)
                continue
            }
            val node = item.node ?: continue
            if (node.word != null) {
                pq.add(QueueItem(null, node.word, node.weight))
            }
            for (child in node.children.values) {
                if (child.maxWeight > 0.0) pq.add(QueueItem(child, null, child.maxWeight))
            }
        }
        return out
    }
}

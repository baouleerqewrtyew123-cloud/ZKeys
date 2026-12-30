package com.zkeys.keyboard

import android.content.Context
import java.io.File
import java.util.TreeMap

/** Личный словарь: стартовые слова + то, что вы печатаете. Можно импортировать свой список слов. */
class Dict private constructor(ctx: Context) {
    private val map = TreeMap<String, Int>()
    private val file = File(ctx.applicationContext.filesDir, "dict.txt")
    private var dirty = false

    companion object {
        @Volatile
        private var inst: Dict? = null

        fun get(c: Context): Dict = inst ?: synchronized(this) { inst ?: Dict(c).also { inst = it } }

        private const val RU = "и в не на я что он с как это она они мы вы ты но по так его все к за из у же от бы то да ну " +
            "привет здравствуйте пока спасибо пожалуйста хорошо ладно конечно сейчас потом сегодня завтра вчера можно нужно надо будет есть " +
            "был была были быть если когда где куда почему зачем очень тоже только ещё уже тут там здесь давай давайте скажи сделай посмотри " +
            "работа дом друг время день ночь утро вечер человек люди жизнь дело слово место раз рука глаз голова сказать знать хотеть мочь идти " +
            "думать видеть стоит можешь можете хочу хотим буду будем готово понял поняла отлично класс супер круто ок окей добрый день доброе утро " +
            "клавиатура клавиатуру телефон сообщение написать отправить текст перевод исправить код программа проект"
        private const val EN = "the be to of and a in that have i it for not on with he as you do at this but his by from they we say her she or an " +
            "will my one all would there their what so up out if about who get which go me when make can like time no just him know take " +
            "hello hi thanks thank please okay yes sure great good sorry today tomorrow yesterday now later maybe really because with without " +
            "keyboard message write send text fix code project phone work home friend love see think want need look give use find tell ask"

        val startersRu = listOf("Привет", "Я", "Ты", "Ну", "Что")
        val startersEn = listOf("I", "Hi", "The", "Hello", "What")
    }

    init {
        seed()
        load()
    }

    private fun seed() {
        map.clear()
        var f = 1000
        for (w in RU.split(" ")) if (w.isNotEmpty()) map.putIfAbsent(w, f--)
        f = 1000
        for (w in EN.split(" ")) if (w.isNotEmpty()) map.putIfAbsent(w, f--)
    }

    private fun load() {
        try {
            if (!file.exists()) return
            file.forEachLine { l ->
                val t = l.split("\t")
                if (t.isNotEmpty() && t[0].isNotBlank()) {
                    val fr = t.getOrNull(1)?.toIntOrNull() ?: 1
                    map[t[0]] = fr
                }
            }
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        try {
            file.bufferedWriter().use { w ->
                for ((k, v) in map) w.write("$k\t$v\n")
            }
            dirty = false
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun learn(word: String) {
        val w = word.lowercase()
        if (w.length < 2 || w.any { it.isDigit() }) return
        map[w] = (map[w] ?: 0) + 25
        dirty = true
    }

    @Synchronized
    fun suggest(prefix: String, n: Int): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val low = prefix.lowercase()
        val sub = map.subMap(low, low + '\uffff')
        val best = ArrayList<Map.Entry<String, Int>>()
        var scanned = 0
        for (e in sub.entries) {
            if (++scanned > 6000) break
            if (e.key == low) continue
            if (best.size < n) {
                best.add(e)
                best.sortByDescending { it.value }
            } else if (e.value > best[best.size - 1].value) {
                best[best.size - 1] = e
                best.sortByDescending { it.value }
            }
        }
        val upAll = prefix.length > 1 && prefix == prefix.uppercase()
        val cap = prefix[0].isUpperCase()
        return best.map {
            val k = it.key
            if (upAll) k.uppercase() else if (cap) k.replaceFirstChar { c -> c.uppercase() } else k
        }
    }

    @Synchronized
    fun known(w: String): Boolean = map.containsKey(w.lowercase())

    /** Слова, которые пользователь сам набирал или загрузил (частота выше стартовой), самые частые первыми. */
    @Synchronized
    fun learnedWords(): List<String> =
        map.entries.filter { it.value >= 25 && it.value != 1000 && it.key.length >= 2 }
            .sortedByDescending { it.value }.take(2000).map { it.key }

    @Synchronized
    fun importText(text: String): Int {
        var n = 0
        var f = 600
        for (line in text.lineSequence()) {
            val t = line.trim().split(Regex("[\\s\\t,;]+"))
            val w = t.firstOrNull()?.lowercase() ?: continue
            if (w.length < 2) continue
            val fr = t.getOrNull(1)?.toIntOrNull() ?: f
            map[w] = max(map[w] ?: 0, fr)
            if (f > 1) f--
            n++
        }
        dirty = true
        save()
        return n
    }

    @Synchronized
    fun reset() {
        seed()
        dirty = true
        save()
    }

    private fun max(a: Int, b: Int) = if (a > b) a else b
}

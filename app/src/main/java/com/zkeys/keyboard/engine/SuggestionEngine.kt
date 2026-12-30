package com.zkeys.keyboard.engine

import android.content.Context
import com.zkeys.keyboard.spatial.KeyboardModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ln

/**
 * Локальный движок подсказок и исправления опечаток.
 *
 * Возможности:
 *  - автодополнение по префиксу через Trie (best-first top-K);
 *  - исправление опечаток через SymSpell + взвешенное расстояние по раскладке;
 *  - учёт соседних клавиш (touchAlts) для последней набранной буквы;
 *  - предсказание следующего слова по биграммам/триграммам;
 *  - самообучение: частота слова и N-грамм растёт в SQLite и в памяти.
 *
 * Все тяжёлые операции (загрузка словаря, запрос к SQLite) выполняются
 * в корутинах на Dispatchers.IO / Dispatchers.Default. Горячий путь
 * (suggest) работает только с памятью и укладывается в единицы миллисекунд.
 */
class SuggestionEngine(private val ctx: Context) {

    private class LangData(
        val trie: Trie,
        val symSpell: SymSpell,
        val ngram: NgramModel,
        val db: DictionaryDb
    )

    private sealed class LearnOp {
        data class Word(val lang: String, val word: String) : LearnOp()
        data class Commit(
            val lang: String,
            val word: String,
            val prev2: String?,
            val prev1: String?
        ) : LearnOp()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val loaded = HashMap<String, LangData>()
    private val learnChannel = Channel<LearnOp>(Channel.UNLIMITED)

    init {
        // Один писатель в SQLite: очередь самообучения разбирается последовательно.
        scope.launch(Dispatchers.IO) {
            for (op in learnChannel) {
                try {
                    applyLearn(op)
                } catch (e: Throwable) {
                }
            }
        }
    }

    /** Заранее загружает язык в фоне, чтобы первая подсказка не ждала словарь. */
    fun preload(lang: String) {
        if (lang.isEmpty()) return
        synchronized(lock) {
            if (loaded.containsKey(lang)) return
        }
        scope.launch(Dispatchers.IO) {
            try {
                ensureLoaded(lang)
            } catch (e: Throwable) {
            }
        }
    }

    private fun ensureLoaded(lang: String): LangData? {
        synchronized(lock) { loaded[lang]?.let { return it } }
        // Загрузка (SQLite + Trie + SymSpell) идёт вне lock, чтобы главный поток
        // не ждал её при самообучении.
        val data = loadLang(lang) ?: return null
        synchronized(lock) {
            val existing = loaded[lang]
            if (existing != null) {
                data.db.close()
                return existing
            }
            loaded[lang] = data
            return data
        }
    }

    private fun loadLang(lang: String): LangData? {
        return try {
            val db = DictionaryDb(ctx, lang)
            db.open()
            db.prepare()

            val words = db.loadWords(60000)
            val trie = Trie()
            val weighted = ArrayList<Pair<String, Double>>(words.size)
            for (w in words) {
                val weight = ln(1.0 + w.effectiveFreq.toDouble())
                trie.insert(w.word, weight)
                weighted.add(w.word to weight)
            }

            val sym = SymSpell()
            sym.build(weighted)

            val ngram = NgramModel()
            for (b in db.loadBigrams(80000)) {
                ngram.loadBigram(b.first, b.second, b.third)
            }
            for (t in db.loadTrigrams(40000)) {
                ngram.loadTrigram(t.w1, t.w2, t.w3, t.freq)
            }
            // Встроенные разговорные связки: подсказки следующего слова работают
            // даже без сгенерированного JSON с N-граммами.
            BuiltinNgrams.seed(lang, ngram)

            LangData(trie, sym, ngram, db)
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * Подсказки для набираемого слова.
     *
     * @param prefix набранный префикс (в исходном регистре)
     * @param context последние слова перед курсором (хронологически, последнее — в конце)
     * @param touchAlts буквы рядом с точкой касания последней клавиши: (буква, вес 0..1)
     * @param model геометрия текущей раскладки (нужна для соседей и взвешенных опечаток)
     */
    suspend fun suggest(
        prefix: String,
        lang: String,
        context: List<String>,
        touchAlts: List<Pair<Char, Float>>,
        model: KeyboardModel?,
        limit: Int = 3
    ): SuggestionResult {
        if (prefix.isEmpty()) return SuggestionResult.EMPTY
        val data = withContext(Dispatchers.IO) { ensureLoaded(lang) }
            ?: return SuggestionResult(prefix = prefix, lang = lang)
        return withContext(Dispatchers.Default) {
            computeSuggestions(data, prefix, context, touchAlts, model, limit)
        }
    }

    private fun computeSuggestions(
        data: LangData,
        prefix: String,
        context: List<String>,
        touchAlts: List<Pair<Char, Float>>,
        model: KeyboardModel?,
        limit: Int
    ): SuggestionResult {
        val low = prefix.lowercase(Locale.ROOT)
        val scores = HashMap<String, Double>()
        val kinds = HashMap<String, CandidateKind>()

        fun add(word: String, score: Double, kind: CandidateKind) {
            val w = word.lowercase(Locale.ROOT)
            if (w.isEmpty() || w.length > 48) return
            if (w.any { it.isDigit() }) return
            val old = scores[w]
            if (old == null || score > old) {
                scores[w] = score
                kinds[w] = kind
            }
        }

        // 1. Точное продолжение префикса.
        val prefixBonus = low.length * 0.06
        for ((w, weight) in data.trie.completions(low, 16)) {
            add(w, weight + prefixBonus, CandidateKind.COMPLETION)
        }

        // 2. Само набранное слово, если оно есть в словаре.
        val exactWeight = data.trie.weight(low)
        if (exactWeight > 0.0) {
            add(low, exactWeight * 1.25 + 1.0, CandidateKind.EXACT)
        }

        // 3. Варианты с соседними буквами (промах по клавише).
        val positions = when {
            low.length <= 3 -> low.indices.toList()
            else -> listOf(low.length - 1, low.length - 2).filter { it >= 0 }
        }
        for (pos in positions) {
            val ch = low[pos]
            val neighbors = model?.neighborsOf(ch) ?: emptyList()
            var used = 0
            for ((nch, nw) in neighbors) {
                if (nch == ch) continue
                if (used++ >= 4) break
                val variant = low.substring(0, pos) + nch + low.substring(pos + 1)
                val penalty = (if (pos == low.length - 1) 0.55 else 0.35) * nw * 0.9
                for ((w, weight) in data.trie.completions(variant, 6)) {
                    add(w, weight * penalty, CandidateKind.COMPLETION)
                }
                val vw = data.trie.weight(variant)
                if (vw > 0.0) add(variant, vw * penalty * 1.1, CandidateKind.TYPO_FIX)
            }
        }

        // 4. Реальные соседние буквы из точки касания последней клавиши.
        if (touchAlts.isNotEmpty() && low.isNotEmpty()) {
            val last = low[low.length - 1]
            for ((ch, w) in touchAlts) {
                if (ch == last) continue
                val variant = low.dropLast(1) + ch
                val penalty = 0.75 * w
                for ((word, weight) in data.trie.completions(variant, 6)) {
                    add(word, weight * penalty, CandidateKind.COMPLETION)
                }
                val vw = data.trie.weight(variant)
                if (vw > 0.0) add(variant, vw * penalty * 1.1, CandidateKind.TYPO_FIX)
            }
        }

        // 5. SymSpell: исправление опечаток с учётом расстояния между клавишами.
        val maxD = if (low.length <= 4) 1.0 else 2.0
        val subCost: (Char, Char) -> Double = { a, b ->
            model?.substitutionCost(a, b) ?: if (a == b) 0.0 else 1.0
        }
        val cost: (String, String) -> Double = { a, b -> SymSpell.weightedOsa(a, b, subCost) }
        val typo = data.symSpell.lookup(
            query = low,
            maxDist = maxD,
            limit = 10,
            weightOf = { w -> data.trie.weight(w) },
            cost = cost
        )
        for ((w, score) in typo) {
            add(w, score * 0.95, CandidateKind.TYPO_FIX)
        }

        // 6. Контекстный бонус по биграммам/триграммам.
        val prev1 = context.getOrNull(context.size - 1)?.lowercase(Locale.ROOT)
        val prev2 = context.getOrNull(context.size - 2)?.lowercase(Locale.ROOT)
        if (prev1 != null && prev1.isNotEmpty()) {
            for (w in scores.keys.toList()) {
                val bf = data.ngram.bigramFreq(prev1, w)
                if (bf > 0) scores[w] = (scores[w] ?: 0.0) + ln(1.0 + bf) * 0.35
                if (prev2 != null && prev2.isNotEmpty()) {
                    val tf = data.ngram.trigramFreq(prev2, prev1, w)
                    if (tf > 0) scores[w] = (scores[w] ?: 0.0) + ln(1.0 + tf) * 0.45
                }
            }
        }

        val sorted = scores.entries
            .sortedByDescending { it.value }
            .map { Candidate(it.key, it.value, kinds[it.key] ?: CandidateKind.COMPLETION) }

        // Центральный кандидат: если набранное слово уже есть в словаре,
        // оставляем его (пробел не должен ломать правильное слово).
        val exactKnown = exactWeight > 0.0
        val top = sorted.firstOrNull()
        val centerWord: String? = when {
            exactKnown -> low
            top != null -> top.word
            else -> null
        }

        fun applyCase(word: String): String {
            if (word == low) return prefix
            if (prefix.length > 1 && prefix == prefix.uppercase(Locale.ROOT)) {
                return word.uppercase(Locale.ROOT)
            }
            if (prefix[0].isUpperCase()) {
                return word.replaceFirstChar { it.uppercase(Locale.ROOT) }
            }
            return word
        }

        val center = centerWord?.let { applyCase(it) }
        val centerKind: CandidateKind? = when {
            exactKnown -> CandidateKind.EXACT
            top != null -> top.kind
            else -> null
        }
        val alts = sorted.asSequence()
            .map { it.word }
            .filter { it != centerWord }
            .distinct()
            .take(2)
            .map { applyCase(it) }
            .toList()

        val all = sorted.take(limit + 2).map {
            Candidate(applyCase(it.word), it.score, it.kind)
        }

        return SuggestionResult(
            center = center,
            centerKind = centerKind,
            left = alts.getOrNull(0),
            right = alts.getOrNull(1),
            all = all,
            prefix = prefix,
            lang = data.db.lang
        )
    }

    /** Предсказание следующего слова по последним 1–2 словам. */
    suspend fun predictNext(
        lang: String,
        prev2: String?,
        prev1: String?,
        limit: Int = 3
    ): SuggestionResult {
        val p1 = prev1?.lowercase(Locale.ROOT)
        if (p1 == null || p1.isEmpty()) return SuggestionResult.EMPTY
        val data = withContext(Dispatchers.IO) { ensureLoaded(lang) } ?: return SuggestionResult.EMPTY
        return withContext(Dispatchers.Default) {
            val scores = HashMap<String, Double>()
            val p2 = prev2?.lowercase(Locale.ROOT)
            if (p2 != null && p2.isNotEmpty()) {
                for ((w, f) in data.ngram.predictTrigram(p2, p1)) {
                    scores[w] = (scores[w] ?: 0.0) + ln(1.0 + f) * 1.25
                }
            }
            for ((w, f) in data.ngram.predictBigram(p1)) {
                scores[w] = (scores[w] ?: 0.0) + ln(1.0 + f) * 1.0
            }
            val sorted = scores.entries.sortedByDescending { it.value }.take(limit)
            if (sorted.isEmpty()) return@withContext SuggestionResult.EMPTY
            val words = sorted.map { it.key }
            SuggestionResult(
                center = words.getOrNull(0),
                left = words.getOrNull(1),
                right = words.getOrNull(2),
                all = sorted.map { Candidate(it.key, it.value, CandidateKind.NEXT_WORD) },
                lang = lang
            )
        }
    }

    /** Проверка слова по уже загруженному словарю (без блокировки). */
    fun isKnownLoaded(word: String, lang: String): Boolean {
        val data = synchronized(lock) { loaded[lang] } ?: return false
        return data.trie.contains(word.lowercase(Locale.ROOT))
    }

    /** Увеличивает вес слова в памяти; новое слово добавляет в Trie. */
    private fun boostTrie(data: LangData, w: String, delta: Double) {
        if (data.trie.contains(w)) {
            data.trie.addWeight(w, delta)
        } else {
            // Новое слово пользователя: вес как у выученного (user_freq = 1).
            data.trie.insert(w, ln(1.0 + 5000.0) + delta)
        }
    }

    /** Самообучение отдельного слова (например, после свайпа). */
    fun learnWord(word: String, lang: String) {
        val w = DictionaryDb.normalize(word)
        if (w.length < 2) return
        val data = synchronized(lock) { loaded[lang] }
        if (data != null) boostTrie(data, w, 0.8)
        learnChannel.trySend(LearnOp.Word(lang, w))
    }

    /**
     * Самообучение после ввода/выбора слова: увеличивает вес слова,
     * биграммы (prev1 → word) и триграммы (prev2, prev1 → word).
     */
    fun learnCommit(word: String, lang: String, prev2: String?, prev1: String?) {
        val w = DictionaryDb.normalize(word)
        if (w.length < 2) return
        val p1 = prev1?.let { DictionaryDb.normalize(it) }?.takeIf { it.isNotEmpty() }
        val p2 = prev2?.let { DictionaryDb.normalize(it) }?.takeIf { it.isNotEmpty() }
        val data = synchronized(lock) { loaded[lang] }
        if (data != null) {
            boostTrie(data, w, 1.2)
            if (p1 != null) data.ngram.learnBigram(p1, w, 1)
            if (p1 != null && p2 != null) data.ngram.learnTrigram(p2, p1, w, 1)
        }
        learnChannel.trySend(LearnOp.Commit(lang, w, p2, p1))
    }

    private fun applyLearn(op: LearnOp) {
        when (op) {
            is LearnOp.Word -> {
                val data = ensureLoaded(op.lang) ?: return
                data.db.upsertWord(op.word, 1, 1)
            }
            is LearnOp.Commit -> {
                val data = ensureLoaded(op.lang) ?: return
                data.db.upsertWord(op.word, 1, 1)
                if (!op.prev1.isNullOrEmpty()) data.db.upsertBigram(op.prev1, op.word, 1)
                if (!op.prev1.isNullOrEmpty() && !op.prev2.isNullOrEmpty()) {
                    data.db.upsertTrigram(op.prev2, op.prev1, op.word, 1)
                }
            }
        }
    }

    fun close() {
        try {
            learnChannel.close()
        } catch (e: Throwable) {
        }
        scope.cancel()
        synchronized(lock) {
            for (d in loaded.values) d.db.close()
            loaded.clear()
        }
    }
}

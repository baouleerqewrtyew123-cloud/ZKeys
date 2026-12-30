package com.zkeys.keyboard.engine

/** Тип кандидата — влияет на сортировку и на то, можно ли его автозаменять. */
enum class CandidateKind {
    /** Точное продолжение набранного префикса. */
    COMPLETION,
    /** Исправление опечатки (в том числе по соседним клавишам). */
    TYPO_FIX,
    /** Предсказание следующего слова по N-граммам. */
    NEXT_WORD,
    /** Слово из личного словаря пользователя. */
    USER,
    /** Само набранное слово, оно уже есть в словаре. */
    EXACT
}

data class Candidate(
    val word: String,
    val score: Double,
    val kind: CandidateKind = CandidateKind.COMPLETION
)

/**
 * Результат работы движка подсказок.
 *
 * center — самый вероятный кандидат (по нему работает автозамена по пробелу),
 * left/right — альтернативы для боковых слотов панели подсказок.
 */
data class SuggestionResult(
    val center: String? = null,
    val centerKind: CandidateKind? = null,
    val left: String? = null,
    val right: String? = null,
    val all: List<Candidate> = emptyList(),
    val prefix: String = "",
    val lang: String = ""
) {
    val isEmpty: Boolean get() = center == null

    companion object {
        val EMPTY = SuggestionResult()
    }
}

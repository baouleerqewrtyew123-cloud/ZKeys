package com.zkeys.keyboard

import android.graphics.RectF
import android.graphics.Shader
import java.util.Locale

const val T_CHAR = 0
const val T_SHIFT = 1
const val T_DEL = 2
const val T_ENTER = 3
const val T_SPACE = 4
const val T_SYM = 5
const val T_LANG = 6
const val T_MIC = 7
const val T_EMOJI = 8
const val T_TAB = 9
const val T_SPACER = 10

class Key(
    val type: Int,
    val text: String,
    val weight: Float,
    val alts: List<String>,
    val page: Int = 0,
    val fixed: String? = null
) {
    val rect = RectF()
    var hitL = 0f
    var hitT = 0f
    var hitR = 0f
    var hitB = 0f
    var pressed = false
    var label = ""
    var gloss: Shader? = null
    var rim: Shader? = null
}

/**
 * Раскладки задаются обычным текстом: строка = ряд, клавиши через пробел.
 *   q w e          — обычные символы
 *   e/é/è          — символ и его варианты по долгому нажатию
 *   shift:1.5      — служебная клавиша и ширина (по умолчанию 1)
 *   _:0.5          — пустой отступ
 * Служебные: shift del enter space sym sym1 sym2 abc lang comma period mic emoji tab
 * Символы-разделители пишутся словами: colon (:) и slash (/).
 */
object Layouts {
    class Def(val id: String, val title: String, val cyr: Boolean, val rows: String)

    private fun j(vararg r: String) = r.joinToString("\n")

    const val BOTTOM = "sym:1.3 lang comma space:4 period enter:1.5"

    const val CUSTOM_TEMPLATE =
        "1 2 3 4 5 6 7 8 9 0\nq w e r t y u i o p\n_:0.5 a s d f g h j k l _:0.5\nshift:1.5 z x c v b n m del:1.5\n$BOTTOM"

    val builtin: List<Def> = listOf(
        Def("ru", "Русский", true, j(
            "й ц у к е/ё н г ш щ з х",
            "ф ы в а п р о л д ж э",
            "shift:1.4 я ч с м и т ь/ъ б ю del:1.4",
            BOTTOM)),
        Def("ru_abc", "Русский (АБВ)", true, j(
            "а б в г д е/ё ж з и й к",
            "л м н о п р с т у ф х",
            "shift:1.2 ц ч ш щ ы ь/ъ э ю я del:1.2",
            BOTTOM)),
        Def("en", "English", false, j(
            "q w e r t y u i o p",
            "_:0.5 a s d f g h j k l _:0.5",
            "shift:1.5 z x c v b n m del:1.5",
            BOTTOM)),
        Def("en_abc", "English (ABC)", false, j(
            "a b c d e f g h i j",
            "k l m n o p q r s t",
            "shift:1.5 u v w x y z del:1.5",
            BOTTOM)),
        Def("colemak", "Colemak", false, j(
            "q w f p g j l u y ;",
            "a r s t d h n e i o",
            "shift:1.5 z x c v b k m del:1.5",
            BOTTOM)),
        Def("de", "Deutsch", false, j(
            "q w e r t z u i o p ü",
            "a s d f g h j k l ö ä",
            "shift:1.3 y x c v b n m ß del:1.3",
            BOTTOM)),
        Def("fr", "Français", false, j(
            "a z e r t y u i o p",
            "q s d f g h j k l m",
            "shift:1.5 w x c v b n del:1.5",
            BOTTOM)),
        Def("es", "Español", false, j(
            "q w e r t y u i o p",
            "a s d f g h j k l ñ",
            "shift:1.5 z x c v b n m del:1.5",
            BOTTOM)),
        Def("uk", "Українська", true, j(
            "й ц у к е н г/ґ ш щ з х ї",
            "ф і в а п р о л д ж є",
            "shift:1.3 я ч с м и т ь б ю del:1.3",
            BOTTOM)),
        Def("tr", "Türkçe", false, j(
            "q w e r t y u ı o p ğ ü",
            "a s d f g h j k l ş i",
            "shift:1.3 z x c v b n m ö ç del:1.3",
            BOTTOM))
    )

    val SYM1 = j(
        "1 2 3 4 5 6 7 8 9 0",
        "@ # \$ % & - + ( ) /",
        "sym2:1.5 * \" ' colon ; ! ? del:1.5",
        "abc:1.3 lang comma space:4 period enter:1.5")

    val SYM2 = j(
        "1 2 3 4 5 6 7 8 9 0",
        "~ ` | • √ π ÷ × ¶ ∆",
        "sym1:1.5 € £ ¥ ^ ° = { } del:1.5",
        "abc:1.3 lang comma space:4 period enter:1.5")

    val NUMERIC = j(
        "1 2 3 del",
        "4 5 6 enter",
        "7 8 9 period",
        "* 0 # comma")

    const val NUM_ROW = "1 2 3 4 5 6 7 8 9 0"

    private val auto: Map<String, List<String>> = mapOf(
        "a" to listOf("á", "à", "â", "ä", "ã", "å", "ā"),
        "e" to listOf("é", "è", "ê", "ë", "ē"),
        "i" to listOf("í", "ì", "î", "ï", "ī"),
        "o" to listOf("ó", "ò", "ô", "ö", "õ", "ō"),
        "u" to listOf("ú", "ù", "û", "ü", "ū"),
        "y" to listOf("ý", "ÿ"),
        "c" to listOf("ç", "ć", "č"),
        "n" to listOf("ñ", "ń"),
        "s" to listOf("ś", "š"),
        "z" to listOf("ž", "ź", "ż"),
        "l" to listOf("ł"),
        "-" to listOf("–", "—"),
        "?" to listOf("¿"),
        "!" to listOf("¡"),
        "\$" to listOf("€", "£", "¥", "₽")
    )

    fun byId(id: String, custom: String): Def? {
        if (id == "custom") return Def("custom", "Своя", false, custom)
        return builtin.firstOrNull { it.id == id }
    }

    fun allDefs(custom: String): List<Def> = builtin + Def("custom", "Своя", false, custom)

    fun cased(s: String, shift: Int): String {
        if (shift == 0 || s.isEmpty() || s == "ß") return s
        return s.uppercase(Locale.getDefault())
    }

    fun parse(rows: String): List<List<Key>> {
        val out = ArrayList<List<Key>>()
        for (line in rows.split("\n")) {
            val toks = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (toks.isEmpty()) continue
            val r = ArrayList<Key>()
            for (t in toks) r.add(token(t))
            out.add(r)
        }
        return out
    }

    fun numRowKeys(): List<Key> = parse(NUM_ROW)[0]

    private fun token(raw: String): Key {
        var t = raw
        var w = 1f
        if (t.length > 1) {
            val i = t.lastIndexOf(':')
            if (i > 0) {
                val f = t.substring(i + 1).toFloatOrNull()
                if (f != null) {
                    w = f.coerceIn(0.2f, 10f)
                    t = t.substring(0, i)
                }
            }
        }
        val none = emptyList<String>()
        return when (t) {
            "shift" -> Key(T_SHIFT, "", w, none)
            "del" -> Key(T_DEL, "", w, none)
            "enter" -> Key(T_ENTER, "", w, none)
            "space" -> Key(T_SPACE, " ", w, none)
            "sym" -> Key(T_SYM, "", w, none, 1, "#1?")
            "sym1" -> Key(T_SYM, "", w, none, 1, "1/2")
            "sym2" -> Key(T_SYM, "", w, none, 2, "2/2")
            "abc" -> Key(T_SYM, "", w, none, 0, null)
            "lang" -> Key(T_LANG, "", w, none)
            "mic" -> Key(T_MIC, "", w, none)
            "emoji" -> Key(T_EMOJI, "", w, none)
            "tab" -> Key(T_TAB, "", w, none, 0, "Tab")
            "_" -> Key(T_SPACER, "", w, none)
            "comma" -> Key(T_CHAR, ",", w, listOf(";", "'", "\""))
            "period" -> Key(T_CHAR, ".", w, listOf("!", "?", ":", "…", "-"))
            "colon" -> Key(T_CHAR, ":", w, none)
            "slash" -> Key(T_CHAR, "/", w, none)
            else -> {
                if (t.length > 1 && t.contains('/')) {
                    val parts = t.split('/').filter { it.isNotEmpty() }
                    if (parts.isEmpty()) Key(T_CHAR, "/", w, none)
                    else Key(T_CHAR, parts[0], w, parts.drop(1))
                } else {
                    Key(T_CHAR, t, w, auto[t] ?: none)
                }
            }
        }
    }
}

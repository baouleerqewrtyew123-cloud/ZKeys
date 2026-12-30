package com.zkeys.keyboard.engine

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.math.max

/** Строка таблицы words с вычисляемой частотой. */
data class WordEntry(val word: String, val freq: Long, val userFreq: Long) {
    /** Пользовательская частота весит больше базовой — выученные слова всплывают наверх. */
    val effectiveFreq: Long get() = freq + userFreq * 5000L
}

/** Строка таблицы trigrams. */
data class TrigramEntry(val w1: String, val w2: String, val w3: String, val freq: Int)

/**
 * Локальная база SQLite для одного языка: слова, биграммы, триграммы.
 *
 * Файл: filesDir/dict/dict_<lang>.db
 * Если в assets лежит готовый dict_<lang>.db — он копируется при первом запуске.
 * Иначе импортируется dict_<lang>.json, а если нет и его — words_<lang>.txt.
 *
 * Схема описана в docs/DICTIONARY_FORMAT.md.
 */
class DictionaryDb(private val ctx: Context, val lang: String) {

    private val dir = File(ctx.filesDir, "dict")
    private val file = File(dir, "dict_$lang.db")
    private var db: SQLiteDatabase? = null
    private var prebuiltCopied = false

    @Synchronized
    fun open(): SQLiteDatabase {
        db?.let { if (it.isOpen) return it }
        dir.mkdirs()
        copyAssetDbIfNeeded()
        val d = SQLiteDatabase.openOrCreateDatabase(file, null)
        d.execSQL("CREATE TABLE IF NOT EXISTS words(word TEXT PRIMARY KEY, freq INTEGER NOT NULL DEFAULT 0, user_freq INTEGER NOT NULL DEFAULT 0)")
        d.execSQL("CREATE TABLE IF NOT EXISTS bigrams(w1 TEXT NOT NULL, w2 TEXT NOT NULL, freq INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(w1, w2))")
        d.execSQL("CREATE TABLE IF NOT EXISTS trigrams(w1 TEXT NOT NULL, w2 TEXT NOT NULL, w3 TEXT NOT NULL, freq INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(w1, w2, w3))")
        d.execSQL("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT)")
        // Совместимость с готовой базой, где могло не быть user_freq.
        if (!hasColumn(d, "words", "user_freq")) {
            try {
                d.execSQL("ALTER TABLE words ADD COLUMN user_freq INTEGER NOT NULL DEFAULT 0")
            } catch (e: Throwable) {
            }
        }
        try {
            d.execSQL("CREATE INDEX IF NOT EXISTS idx_bigrams_freq ON bigrams(freq DESC)")
            d.execSQL("CREATE INDEX IF NOT EXISTS idx_trigrams_freq ON trigrams(freq DESC)")
        } catch (e: Throwable) {
        }
        db = d
        return d
    }

    private fun hasColumn(d: SQLiteDatabase, table: String, column: String): Boolean {
        try {
            d.rawQuery("PRAGMA table_info($table)", null).use { c ->
                val idx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (idx >= 0 && c.getString(idx) == column) return true
                }
            }
        } catch (e: Throwable) {
        }
        return false
    }

    private fun copyAssetDbIfNeeded() {
        val name = "dict_$lang.db"
        if (!assetExists(name)) return
        if (file.exists() && file.length() > 0) return
        try {
            ctx.assets.open(name).use { input ->
                file.outputStream().use { out -> input.copyTo(out) }
            }
            prebuiltCopied = true
        } catch (e: Throwable) {
            prebuiltCopied = false
        }
    }

    private fun assetExists(name: String): Boolean = try {
        ctx.assets.list("")?.contains(name) == true
    } catch (e: Throwable) {
        false
    }

    /**
     * Готовит базу: копирует prebuilt .db, импортирует .json или сеет слова из words_<lang>.txt.
     * Возвращает true, если база была наполнена из ассета.
     */
    fun prepare(): Boolean {
        val d = open()
        if (prebuiltCopied) return true

        val jsonName = "dict_$lang.json"
        if (assetExists(jsonName) && getMeta("json_imported") != jsonName) {
            try {
                ctx.assets.open(jsonName).use { importJson(it) }
                setMeta("json_imported", jsonName)
                return true
            } catch (e: Throwable) {
            }
        }

        if (wordCount() == 0) {
            val txt = "words_$lang.txt"
            if (assetExists(txt)) {
                try {
                    ctx.assets.open(txt).use { seedFromWordsTxt(it) }
                    return true
                } catch (e: Throwable) {
                }
            }
        }
        return false
    }

    // ------------------------------------------------------------------ импорт

    /**
     * Импорт JSON-словаря (формат описан в docs/DICTIONARY_FORMAT.md).
     * Поддерживаются как компактные массивы, так и объекты:
     *   "words": [["привет", 125000], ...]  или  [{"w":"привет","f":125000}, ...]
     */
    fun importJson(input: InputStream): Int {
        val d = open()
        var count = 0
        val reader = JsonReader(input.bufferedReader(Charsets.UTF_8))
        reader.isLenient = true
        d.beginTransaction()
        try {
            val stWord = d.compileStatement("INSERT OR REPLACE INTO words(word, freq, user_freq) VALUES(?, ?, 0)")
            val stBi = d.compileStatement("INSERT OR REPLACE INTO bigrams(w1, w2, freq) VALUES(?, ?, ?)")
            val stTri = d.compileStatement("INSERT OR REPLACE INTO trigrams(w1, w2, w3, freq) VALUES(?, ?, ?, ?)")

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "words" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val e = readWordEntry(reader) ?: continue
                            stWord.bindString(1, e.first)
                            stWord.bindLong(2, e.second)
                            stWord.executeInsert()
                            count++
                        }
                        reader.endArray()
                    }
                    "bigrams" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val e = readBigramEntry(reader) ?: continue
                            stBi.bindString(1, e.first)
                            stBi.bindString(2, e.second)
                            stBi.bindLong(3, e.third.toLong())
                            stBi.executeInsert()
                            count++
                        }
                        reader.endArray()
                    }
                    "trigrams" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val e = readTrigramEntry(reader) ?: continue
                            stTri.bindString(1, e.first.first)
                            stTri.bindString(2, e.first.second)
                            stTri.bindString(3, e.second.first)
                            stTri.bindLong(4, e.second.second.toLong())
                            stTri.executeInsert()
                            count++
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            d.setTransactionSuccessful()
        } finally {
            try {
                d.endTransaction()
            } catch (e: Throwable) {
            }
            try {
                reader.close()
            } catch (e: Throwable) {
            }
        }
        return count
    }

    private fun readWordEntry(r: JsonReader): Pair<String, Long>? {
        return when (r.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                r.beginArray()
                val w = if (r.hasNext()) r.nextString() else ""
                val f = if (r.hasNext()) nextLong(r) else 1L
                while (r.hasNext()) r.skipValue()
                r.endArray()
                val word = normalize(w)
                if (word.isEmpty()) null else word to max(1L, f)
            }
            JsonToken.BEGIN_OBJECT -> {
                r.beginObject()
                var w = ""
                var f = 1L
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "w", "word" -> w = if (r.peek() == JsonToken.NULL) { r.nextNull(); "" } else r.nextString()
                        "f", "freq", "count" -> f = nextLong(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                val word = normalize(w)
                if (word.isEmpty()) null else word to max(1L, f)
            }
            else -> {
                r.skipValue()
                null
            }
        }
    }

    private fun readBigramEntry(r: JsonReader): Triple<String, String, Int>? {
        return when (r.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                r.beginArray()
                val w1 = if (r.hasNext()) r.nextString() else ""
                val w2 = if (r.hasNext()) r.nextString() else ""
                val f = if (r.hasNext()) nextLong(r) else 1L
                while (r.hasNext()) r.skipValue()
                r.endArray()
                val a = normalize(w1)
                val b = normalize(w2)
                if (a.isEmpty() || b.isEmpty()) null else Triple(a, b, max(1L, f).toInt())
            }
            JsonToken.BEGIN_OBJECT -> {
                r.beginObject()
                var w1 = ""
                var w2 = ""
                var f = 1L
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "w1", "a" -> w1 = r.nextString()
                        "w2", "b" -> w2 = r.nextString()
                        "f", "freq", "count" -> f = nextLong(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                val a = normalize(w1)
                val b = normalize(w2)
                if (a.isEmpty() || b.isEmpty()) null else Triple(a, b, max(1L, f).toInt())
            }
            else -> {
                r.skipValue()
                null
            }
        }
    }

    private fun readTrigramEntry(r: JsonReader): Pair<Pair<String, String>, Pair<String, Int>>? {
        return when (r.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                r.beginArray()
                val w1 = if (r.hasNext()) r.nextString() else ""
                val w2 = if (r.hasNext()) r.nextString() else ""
                val w3 = if (r.hasNext()) r.nextString() else ""
                val f = if (r.hasNext()) nextLong(r) else 1L
                while (r.hasNext()) r.skipValue()
                r.endArray()
                val a = normalize(w1)
                val b = normalize(w2)
                val c = normalize(w3)
                if (a.isEmpty() || b.isEmpty() || c.isEmpty()) null
                else (a to b) to (c to max(1L, f).toInt())
            }
            JsonToken.BEGIN_OBJECT -> {
                r.beginObject()
                var w1 = ""
                var w2 = ""
                var w3 = ""
                var f = 1L
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "w1", "a" -> w1 = r.nextString()
                        "w2", "b" -> w2 = r.nextString()
                        "w3", "c" -> w3 = r.nextString()
                        "f", "freq", "count" -> f = nextLong(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                val a = normalize(w1)
                val b = normalize(w2)
                val c = normalize(w3)
                if (a.isEmpty() || b.isEmpty() || c.isEmpty()) null
                else (a to b) to (c to max(1L, f).toInt())
            }
            else -> {
                r.skipValue()
                null
            }
        }
    }

    private fun nextLong(r: JsonReader): Long {
        return when (r.peek()) {
            JsonToken.NUMBER -> r.nextLong()
            JsonToken.STRING -> r.nextString().toLongOrNull() ?: 1L
            else -> {
                r.skipValue()
                1L
            }
        }
    }

    /** Засевает словарь из старого words_<lang>.txt (слово на строку, по убыванию частоты). */
    fun seedFromWordsTxt(input: InputStream): Int {
        val d = open()
        val lines = input.bufferedReader(Charsets.UTF_8).readLines()
        val n = lines.size
        var count = 0
        d.beginTransaction()
        try {
            val st = d.compileStatement("INSERT OR IGNORE INTO words(word, freq, user_freq) VALUES(?, ?, 0)")
            var rank = 0
            for (line in lines) {
                val t = line.trim()
                if (t.isEmpty()) continue
                val parts = t.split('\t', ' ')
                val word = normalize(parts[0])
                if (word.isEmpty()) continue
                val freq = parts.getOrNull(1)?.toLongOrNull() ?: ((n - rank) * 10L + 1L)
                st.bindString(1, word)
                st.bindLong(2, max(1L, freq))
                st.executeInsert()
                count++
                rank++
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return count
    }

    // ------------------------------------------------------------------ чтение

    fun wordCount(): Int {
        val d = open()
        d.rawQuery("SELECT COUNT(*) FROM words", null).use { c ->
            if (c.moveToFirst()) return c.getInt(0)
        }
        return 0
    }

    fun loadWords(limit: Int): List<WordEntry> {
        val out = ArrayList<WordEntry>(minOf(limit, 60000))
        val d = open()
        d.rawQuery(
            "SELECT word, freq, user_freq FROM words ORDER BY (freq + user_freq * 5000) DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(WordEntry(c.getString(0), c.getLong(1), c.getLong(2)))
            }
        }
        return out
    }

    fun loadBigrams(limit: Int): List<Triple<String, String, Int>> {
        val out = ArrayList<Triple<String, String, Int>>(minOf(limit, 80000))
        val d = open()
        d.rawQuery("SELECT w1, w2, freq FROM bigrams ORDER BY freq DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) out.add(Triple(c.getString(0), c.getString(1), c.getInt(2)))
        }
        return out
    }

    fun loadTrigrams(limit: Int): List<TrigramEntry> {
        val out = ArrayList<TrigramEntry>(minOf(limit, 40000))
        val d = open()
        d.rawQuery("SELECT w1, w2, w3, freq FROM trigrams ORDER BY freq DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) out.add(TrigramEntry(c.getString(0), c.getString(1), c.getString(2), c.getInt(3)))
        }
        return out
    }

    // ------------------------------------------------------------------ самообучение

    @Synchronized
    fun upsertWord(word: String, deltaUser: Int, deltaFreq: Int) {
        val w = normalize(word)
        if (w.isEmpty()) return
        val d = open()
        d.execSQL("INSERT OR IGNORE INTO words(word, freq, user_freq) VALUES(?, 0, 0)", arrayOf(w))
        d.execSQL(
            "UPDATE words SET user_freq = user_freq + ?, freq = freq + ? WHERE word = ?",
            arrayOf(deltaUser, deltaFreq, w)
        )
    }

    @Synchronized
    fun upsertBigram(w1: String, w2: String, delta: Int) {
        val a = normalize(w1)
        val b = normalize(w2)
        if (a.isEmpty() || b.isEmpty()) return
        val d = open()
        d.execSQL("INSERT OR IGNORE INTO bigrams(w1, w2, freq) VALUES(?, ?, 0)", arrayOf(a, b))
        d.execSQL("UPDATE bigrams SET freq = freq + ? WHERE w1 = ? AND w2 = ?", arrayOf(delta, a, b))
    }

    @Synchronized
    fun upsertTrigram(w1: String, w2: String, w3: String, delta: Int) {
        val a = normalize(w1)
        val b = normalize(w2)
        val c = normalize(w3)
        if (a.isEmpty() || b.isEmpty() || c.isEmpty()) return
        val d = open()
        d.execSQL("INSERT OR IGNORE INTO trigrams(w1, w2, w3, freq) VALUES(?, ?, ?, 0)", arrayOf(a, b, c))
        d.execSQL(
            "UPDATE trigrams SET freq = freq + ? WHERE w1 = ? AND w2 = ? AND w3 = ?",
            arrayOf(delta, a, b, c)
        )
    }

    // ------------------------------------------------------------------ meta

    fun getMeta(key: String): String? {
        val d = open()
        d.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    fun setMeta(key: String, value: String) {
        val d = open()
        d.execSQL("INSERT OR REPLACE INTO meta(key, value) VALUES(?, ?)", arrayOf(key, value))
    }

    @Synchronized
    fun close() {
        try {
            db?.close()
        } catch (e: Throwable) {
        }
        db = null
    }

    companion object {
        /** Нормализация слова: нижний регистр, только буквы/апостроф/дефис. */
        fun normalize(raw: String): String {
            val s = raw.trim().lowercase(Locale.ROOT)
            if (s.isEmpty()) return ""
            val sb = StringBuilder(s.length)
            for (c in s) {
                if (c.isLetter() || c == '\'' || c == '-') sb.append(c)
            }
            return sb.toString()
        }
    }
}

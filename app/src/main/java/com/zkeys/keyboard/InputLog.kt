package com.zkeys.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Локальный журнал ввода (кейлогер по желанию): что напечатано и что стёрто.
 * Пишется только если пользователь включил «Журнал ввода» (Prefs "logOn").
 * Данные лежат в filesDir/input_log.json и никуда не отправляются.
 */
object InputLog {
    private const val FILE = "input_log.json"
    private const val MAX_ENTRIES = 4000

    class Entry(val index: Int, val time: Long, val kind: Char, val text: String)

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    /** Сколько хранить записи: 0 — час, 1 — сутки, 2 — неделя, 3 — месяц, 4 — всегда. */
    private fun keepMs(keep: Int): Long = when (keep) {
        0 -> 3600_000L
        1 -> 24 * 3600_000L
        2 -> 7 * 24 * 3600_000L
        3 -> 30L * 24 * 3600_000L
        else -> Long.MAX_VALUE
    }

    private fun readArray(ctx: Context): JSONArray = try {
        JSONArray(file(ctx).readText())
    } catch (e: Throwable) {
        JSONArray()
    }

    private fun trim(arr: JSONArray, keep: Int) {
        val cut = if (keepMs(keep) == Long.MAX_VALUE) Long.MAX_VALUE else System.currentTimeMillis() - keepMs(keep)
        var drop = 0
        while (drop < arr.length()) {
            val o = arr.optJSONObject(drop) ?: break
            if (o.optLong("t") >= cut) break
            drop++
        }
        while (arr.length() - drop > MAX_ENTRIES) drop++
        for (i in 0 until drop) arr.remove(0)
    }

    private fun writeArray(ctx: Context, arr: JSONArray) {
        try {
            file(ctx).writeText(arr.toString())
        } catch (e: Throwable) {
        }
    }

    @Synchronized
    fun add(ctx: Context, kind: Char, text: String) {
        if (text.isEmpty()) return
        val prefs = Prefs.get(ctx)
        if (!prefs.sp.getBoolean("logOn", false)) return
        try {
            val arr = readArray(ctx)
            val now = System.currentTimeMillis()
            val last = if (arr.length() > 0) arr.optJSONObject(arr.length() - 1) else null
            if (last != null && last.optString("k") == kind.toString() && now - last.optLong("t") < 2000) {
                val merged = last.optString("s") + text
                arr.put(arr.length() - 1, JSONObject().put("t", now).put("k", kind.toString()).put("s", merged))
            } else {
                arr.put(JSONObject().put("t", now).put("k", kind.toString()).put("s", text))
            }
            trim(arr, prefs.sp.getInt("logKeep", 1))
            writeArray(ctx, arr)
        } catch (e: Throwable) {
        }
    }

    @Synchronized
    fun list(ctx: Context): List<Entry> {
        val arr = readArray(ctx)
        val out = ArrayList<Entry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val s = o.optString("s")
            if (s.isEmpty()) continue
            out.add(Entry(i, o.optLong("t"), o.optString("k").firstOrNull() ?: 'i', s))
        }
        return out
    }

    @Synchronized
    fun clear(ctx: Context) {
        try {
            file(ctx).delete()
        } catch (e: Throwable) {
        }
    }

    /** Удалить одну запись по её индексу в хронологическом списке (отмотка). */
    @Synchronized
    fun removeAt(ctx: Context, index: Int) {
        val arr = readArray(ctx)
        if (index in 0 until arr.length()) {
            arr.remove(index)
            writeArray(ctx, arr)
        }
    }

    /** Удалить последнюю запись (шаг назад). Возвращает текст удалённой записи. */
    @Synchronized
    fun rewindLast(ctx: Context): String {
        val arr = readArray(ctx)
        if (arr.length() == 0) return ""
        val o = arr.optJSONObject(arr.length() - 1)
        val s = o?.optString("s") ?: ""
        arr.remove(arr.length() - 1)
        writeArray(ctx, arr)
        return s
    }

    /** Подчистить старые записи под текущий срок хранения. */
    @Synchronized
    fun prune(ctx: Context) {
        try {
            val arr = readArray(ctx)
            trim(arr, Prefs.get(ctx).sp.getInt("logKeep", 1))
            writeArray(ctx, arr)
        } catch (e: Throwable) {
        }
    }

    fun fullText(ctx: Context): String = list(ctx).joinToString("") { it.text }
}

package com.zkeys.keyboard

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Один клиент для OpenRouter / любого OpenAI-совместимого API / Gemini. */
object AiClient {
    class Cfg(
        val provider: Int,
        val baseUrl: String,
        val key: String,
        val model: String,
        val temp: Float,
        val timeoutS: Int
    )

    private val pool = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    fun cfg(p: Prefs) = Cfg(p.aiProvider, p.aiUrl, p.aiKey, p.aiModel, p.aiTemp, p.aiTimeout)

    /** cb(result, error) вызывается в главном потоке. */
    fun call(cfg: Cfg, system: String, user: String, cb: (String?, String?) -> Unit) {
        pool.execute {
            var res: String? = null
            var err: String? = null
            try {
                res = if (cfg.provider == 3) LocalLlm.generate(cfg.baseUrl, system, user) else request(cfg, system, user)
            } catch (e: Exception) {
                err = e.message ?: e.javaClass.simpleName
            }
            main.post { cb(res, err) }
        }
    }

    private fun request(cfg: Cfg, system: String, user: String): String {
        if (cfg.key.isBlank()) throw RuntimeException("Не указан API-ключ (Настройки → ИИ)")
        val gem = cfg.provider == 2
        val base = cfg.baseUrl.trim().trimEnd('/')
        val model = cfg.model.trim().removePrefix("models/")
        val url = if (gem) "$base/models/$model:generateContent" else "$base/chat/completions"
        val body = JSONObject()
        if (gem) {
            body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            body.put(
                "contents",
                JSONArray().put(
                    JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))
                )
            )
            body.put("generationConfig", JSONObject().put("temperature", cfg.temp.toDouble()))
        } else {
            body.put("model", model)
            body.put("temperature", cfg.temp.toDouble())
            body.put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user))
            )
        }
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = cfg.timeoutS * 1000
            conn.readTimeout = cfg.timeoutS * 1000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (gem) {
                conn.setRequestProperty("x-goog-api-key", cfg.key.trim())
            } else {
                conn.setRequestProperty("Authorization", "Bearer " + cfg.key.trim())
                if (cfg.provider == 0) {
                    conn.setRequestProperty("HTTP-Referer", "https://github.com/zkeys")
                    conn.setRequestProperty("X-Title", "ZKeys")
                }
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val txt = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw RuntimeException("HTTP $code: " + errorText(txt))
            return parse(gem, txt)
        } finally {
            conn.disconnect()
        }
    }

    private fun errorText(txt: String): String {
        return try {
            val o = JSONObject(txt)
            val e = o.opt("error")
            when (e) {
                is JSONObject -> e.optString("message", txt)
                is String -> e
                else -> txt
            }.take(300)
        } catch (ex: Exception) {
            txt.take(300)
        }
    }

    private fun parse(gem: Boolean, txt: String): String {
        val o = JSONObject(txt)
        val out: String
        if (gem) {
            val parts = o.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text", ""))
            out = sb.toString()
        } else {
            out = o.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "")
        }
        val r = out.trim()
        if (r.isEmpty()) throw RuntimeException("Пустой ответ модели")
        return r
    }
}

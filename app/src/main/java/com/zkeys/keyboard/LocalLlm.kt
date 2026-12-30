package com.zkeys.keyboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Локальная LLM (MediaPipe LLM Inference) + загрузка модели с Hugging Face. Модели: файлы .task / .bin (litert-community). */
object LocalLlm {
    private val pool = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var engine: LlmInference? = null
    private var enginePath: String? = null
    @Volatile var downloading = false

    fun init(c: Context) { app = c.applicationContext }

    /** Есть ли Wi-Fi/Ethernet — чтобы не тянуть модель на мобильном трафике без спроса. */
    fun isWifi(c: Context): Boolean {
        return try {
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (e: Throwable) {
            false
        }
    }

    /** Имя файла из ссылки (без query). */
    fun fileName(url: String): String {
        if (url.startsWith("local://")) return url.removePrefix("local://").ifBlank { "model.task" }
        val n = url.trim().substringBefore('?').substringAfterLast('/')
        return n.ifBlank { "model.task" }
    }

    fun file(url: String): File? {
        val c = app ?: return null
        return File(File(c.filesDir, "models"), fileName(url))
    }

    /** .task / .litertlm — это zip-архивы, начинаются с байтов 'PK'. */
    fun isZip(f: File): Boolean = try {
        f.inputStream().use { i -> val b = ByteArray(2); i.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() }
    } catch (e: Throwable) { false }

    fun isReady(url: String): Boolean = file(url)?.let { it.exists() && it.length() > 0 } ?: false

    /** Ссылка: https://huggingface.co/<repo>/resolve/main/<файл>. Допускается /blob/ — заменяется на /resolve/. */
    fun normalize(url: String): String = url.trim().replace("/blob/", "/resolve/")

    /** progress(процент или -1, ошибка/null) в главном потоке; финал: 100 + null. */
    fun download(rawUrl: String, token: String, progress: (Int, String?) -> Unit) {
        if (downloading) return
        val url = normalize(rawUrl)
        val target = file(url)
        if (target == null || !url.startsWith("https://")) {
            progress(-1, "Нужна ссылка https://huggingface.co/…/resolve/main/файл.task")
            return
        }
        downloading = true
        pool.execute {
            var err: String? = null
            val tmp = File(target.parentFile, target.name + ".part")
            try {
                target.parentFile?.mkdirs()
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer " + token.trim())
                conn.connectTimeout = 20000
                conn.readTimeout = 30000
                val code = conn.responseCode
                if (code !in 200..299) throw RuntimeException("HTTP $code" + if (code == 401 || code == 403) " (нужен токен HF / принять лицензию модели)" else "")
                val total = conn.contentLengthLong
                var done = 0L
                var lastPct = -1
                conn.inputStream.use { ins ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) { lastPct = pct; main.post { progress(pct, null) } }
                            }
                        }
                    }
                }
                conn.disconnect()
                if (!isZip(tmp)) { tmp.delete(); throw RuntimeException("Скачан не файл модели (по ссылке открылась страница). Проверьте ссылку и токен") }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) throw RuntimeException("Не удалось сохранить файл")
                engine = null; enginePath = null
            } catch (e: Throwable) {
                tmp.delete()
                err = e.message ?: e.javaClass.simpleName
            }
            downloading = false
            main.post { if (err == null) progress(100, null) else progress(-1, err) }
        }
    }

    fun delete(url: String) {
        engine = null; enginePath = null
        file(url)?.delete()
    }

    /** Вызывать из фонового потока. */
    fun generate(url: String, system: String, user: String): String {
        val c = app ?: throw RuntimeException("Модель не готова")
        val f = file(url)
        if (f == null || !f.exists()) throw RuntimeException("Модель не скачана (Настройки → ИИ → Локально)")
        val e: LlmInference = synchronized(this) {
            if (engine == null || enginePath != f.absolutePath) {
                val opts = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(f.absolutePath)
                    .setMaxTokens(1024)
                    .build()
                engine = LlmInference.createFromOptions(c, opts)
                enginePath = f.absolutePath
            }
            engine!!
        }
        if (!isZip(f)) throw RuntimeException("Файл модели повреждён или не .task. Выберите его заново")
        val out = e.generateResponse(template(f.name, system, user)).trim()
            .removeSuffix("<end_of_turn>").removeSuffix("<|im_end|>").trim()
        if (out.isEmpty()) throw RuntimeException("Модель ничего не вернула: выделите фрагмент короче и повторите")
        return out
    }

    /** Одно следующее слово после текста. Вызывать из фонового потока. */
    fun predictNext(url: String, context: String): String? {
        val out = generate(url,
            "Ты предсказываешь следующее слово текста. Верни ТОЛЬКО одно следующее слово, без пунктуации и пояснений.",
            context.takeLast(300))
        return out.split(Regex("\\s+")).firstOrNull()?.trim { !it.isLetter() }
            ?.takeIf { it.isNotEmpty() && it.length < 25 }
    }

    private fun template(name: String, system: String, user: String): String {
        val n = name.lowercase()
        return when {
            n.contains("gemma") -> "<start_of_turn>user\n$system\n\n$user<end_of_turn>\n<start_of_turn>model\n"
            n.contains("qwen") || n.contains("smollm") ->
                "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n"
            else -> "$system\n\n$user\n"
        }
    }
}

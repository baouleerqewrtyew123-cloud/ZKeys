package com.zkeys.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File

/**
 * Локальная LLM (MediaPipe LLM Inference). Только локальный файл на устройстве:
 * никаких скачиваний из сети. Подходит любой файл модели — строгой проверки
 * расширения и формата нет, если файл не подходит, MediaPipe сам сообщит об ошибке.
 */
object LocalLlm {
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var engine: LlmInference? = null
    private var enginePath: String? = null

    fun init(c: Context) { app = c.applicationContext }

    /** Имя файла из строки local:// или из пути/ссылки (без query). */
    fun fileName(url: String): String {
        if (url.startsWith("local://")) return url.removePrefix("local://").ifBlank { "model.bin" }
        val n = url.trim().substringBefore('?').substringAfterLast('/')
        return n.ifBlank { "model.bin" }
    }

    fun file(url: String): File? {
        val c = app ?: return null
        return File(File(c.filesDir, "models"), fileName(url))
    }

    /** Файл выбран и не пустой. Формат не проверяем намеренно. */
    fun isReady(url: String): Boolean = file(url)?.let { it.exists() && it.length() > 0L } ?: false

    fun delete(url: String) {
        engine = null
        enginePath = null
        file(url)?.delete()
    }

    /** Вызывать из фонового потока. */
    fun generate(url: String, system: String, user: String): String {
        val c = app ?: throw RuntimeException("Модель не готова")
        val f = file(url)
        if (f == null || !f.exists()) {
            throw RuntimeException("Файл модели не выбран (Настройки → ИИ-редактор → Локально)")
        }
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
        val out = e.generateResponse(template(f.name, system, user)).trim()
            .removeSuffix("<end_of_turn>")
            .removeSuffix("<|im_end|>")
            .removeSuffix("</s>")
            .removeSuffix("[/INST]")
            .trim()
        if (out.isEmpty()) throw RuntimeException("Модель ничего не вернула: выделите фрагмент короче и повторите")
        return out
    }

    /** Одно следующее слово после текста. Вызывать из фонового потока. */
    fun predictNext(url: String, context: String): String? {
        val out = generate(
            url,
            "Ты предсказываешь следующее слово текста. Верни ТОЛЬКО одно следующее слово, без пунктуации и пояснений.",
            context.takeLast(300)
        )
        return out.split(Regex("\\s+")).firstOrNull()?.trim { !it.isLetter() }
            ?.takeIf { it.isNotEmpty() && it.length < 25 }
    }

    private fun template(name: String, system: String, user: String): String {
        val n = name.lowercase()
        return when {
            n.contains("gemma") -> "<start_of_turn>user\n$system\n\n$user<end_of_turn>\n<start_of_turn>model\n"
            n.contains("llama") || n.contains("mistral") || n.contains("phi") ->
                "[INST] $system\n\n$user [/INST]"
            else -> "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n"
        }
    }
}

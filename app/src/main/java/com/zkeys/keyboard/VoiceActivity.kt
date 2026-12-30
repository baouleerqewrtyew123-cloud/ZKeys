package com.zkeys.keyboard

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast

/**
 * Невидимая активность. Два режима:
 *  - EXTRA_PERM: запросить разрешение на микрофон и сообщить клавиатуре (ACTION_PERM);
 *  - иначе: запасной вариант — системное окно распознавания речи (ACTION отдаёт текст).
 */
class VoiceActivity : Activity() {
    companion object {
        const val ACTION = "com.zkeys.keyboard.VOICE_RESULT"
        const val ACTION_PERM = "com.zkeys.keyboard.VOICE_PERM"
        const val EXTRA_PERM = "perm"
    }

    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (intent.getBooleanExtra(EXTRA_PERM, false)) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                done(true)
            } else {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
            }
            return
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите")
        try {
            startActivityForResult(i, 1)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "На устройстве нет распознавания речи", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun done(granted: Boolean) {
        sendBroadcast(Intent(ACTION_PERM).setPackage(packageName).putExtra("granted", granted))
        finish()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        done(res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (res == RESULT_OK) {
            val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                sendBroadcast(Intent(ACTION).setPackage(packageName).putExtra("text", t))
            }
        }
        finish()
    }
}

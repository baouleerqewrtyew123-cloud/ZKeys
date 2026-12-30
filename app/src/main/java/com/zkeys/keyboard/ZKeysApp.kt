package com.zkeys.keyboard

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Ловит необработанные исключения и пишет стек в filesDir/crash.txt (настройки покажут его при следующем запуске). */
class ZKeysApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                File(filesDir, "crash.txt").writeText("${System.currentTimeMillis()}\n${t.name}\n${sw}")
            } catch (ignored: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }
}

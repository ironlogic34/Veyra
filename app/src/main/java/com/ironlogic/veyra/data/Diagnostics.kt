package com.ironlogic.veyra.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime

/** Writes the reason of a crash to a small file inside the app, so that it can be shared. */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "crash.txt")

    /** [show] opens the crash screen; it must be in another process. */
    fun install(context: Context, show: Intent) {
        val app = context.applicationContext
        val next = Thread.getDefaultUncaughtExceptionHandler()
        // The crash screen's own process must not open itself again and again.
        val inCrashScreen = runCatching { File("/proc/self/cmdline").readText().contains(":crash") }.getOrDefault(false)
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val shown = runCatching {
                val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
                val report = "Veyra $version crash\n${LocalDateTime.now()}\n" +
                    "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n" +
                    "Thread: ${thread.name}\n\n${error.stackTraceToString().take(40_000)}"
                file(app).writeText(report)
                if (!inCrashScreen) {
                    app.startActivity(show.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
                !inCrashScreen
            }.getOrDefault(false)
            if (shown) {
                android.os.Process.killProcess(android.os.Process.myPid())
            } else {
                next?.uncaughtException(thread, error)
            }
        }
    }

    fun read(context: Context): String? = file(context).takeIf { it.isFile }?.readText()

    fun clear(context: Context) {
        file(context).delete()
    }

    fun share(context: Context) {
        val text = read(context) ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Veyra crash log")
            .putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Share crash log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** What the app has been doing lately, shown in the God mode console. Kept in memory only. */
object Trace {
    val lines = mutableStateListOf<String>()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun add(text: String) {
        val line = "${LocalTime.now().withNano(0)}  $text"
        main.post {
            lines.add(line)
            while (lines.size > 200) lines.removeAt(0)
        }
    }
}

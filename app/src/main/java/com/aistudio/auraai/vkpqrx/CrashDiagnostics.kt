package Shabaz.aura.ai

import android.content.Context
import android.os.Process
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

internal object CrashDiagnostics {
    private const val FILE_NAME = "last_crash_report.txt"
    private const val MAX_REPORT_CHARS = 48 * 1024

    fun install(context: Context) {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is RecordingHandler) return
        Thread.setDefaultUncaughtExceptionHandler(RecordingHandler(context.applicationContext, current))
    }

    fun readPrevious(context: Context): String? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return null
        return try {
            file.readText().take(MAX_REPORT_CHARS).takeIf(String::isNotBlank)
        } catch (e: IOException) {
            Log.e("AuraCrash", "Could not read the previous crash report.", e)
            null
        }
    }

    fun clearPrevious(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists() && !file.delete()) {
            Log.w("AuraCrash", "Could not remove the previous crash report.")
        }
    }

    private class RecordingHandler(
        context: Context,
        private val delegate: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        private val reportFile = File(context.filesDir, FILE_NAME)

        override fun uncaughtException(thread: Thread, error: Throwable) {
            try {
                val report = formatCrashReport(thread.name, error).take(MAX_REPORT_CHARS)
                FileOutputStream(reportFile).use { output ->
                    output.write(report.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
            } catch (e: Exception) {
                Log.e("AuraCrash", "Could not save an uncaught crash report.", e)
            }

            val original = delegate
            if (original != null) {
                original.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    internal fun formatCrashReport(threadName: String, error: Throwable): String {
        val trace = StringWriter().also { writer ->
            PrintWriter(writer).use { error.printStackTrace(it) }
        }.toString()
        val redacted = trace
            .replace(BEARER_TOKEN, "\$1[REDACTED]")
            .replace(SECRET_ASSIGNMENT, "\$1\$2[REDACTED]")
        val timestamp = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis())
        return "Aura crash report\nTime (Unix seconds): $timestamp\nThread: $threadName\n\n$redacted"
    }

    private val BEARER_TOKEN = Regex("(?i)(\\bBearer\\s+)[A-Za-z0-9._~+/-]+=*")
    private val SECRET_ASSIGNMENT = Regex(
        "(?i)(authorization|access[_ -]?token|id[_ -]?token|refresh[_ -]?token|api[_ -]?key)(\\s*[:=]\\s*)[^\\s,;]+",
    )
}

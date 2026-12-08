package com.nexa.finance

import android.content.Context

/** Keeps the last crash (error text only, no messages or amounts) so it can be copied from Settings → Data. */
object CrashNote {
    private const val PREFS = "crash"
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, previous))
    }
    fun last(c: Context): String? = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last", null)
    fun clear(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()

    private class Handler(val app: Context, val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            runCatching {
                val trace = e.stackTraceToString().lines().take(40).joinToString("\n")
                val text = "NEXA ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${java.time.Instant.now()}\n$trace"
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last", text).commit()
            }
            next?.uncaughtException(t, e)
        }
    }
}

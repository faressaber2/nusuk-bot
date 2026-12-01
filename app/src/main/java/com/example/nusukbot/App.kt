package com.example.nusukbot

import android.app.Application

/**
 * Last line of defence. An uncaught error never shows the system "app stopped" dialog:
 * it is written to the log, the run is marked stopped with a friendly Arabic status, and (when the
 * error hit the main thread) the process ends quietly. Android restarts the accessibility service
 * by itself, and the next start begins from a clean state. Errors on background threads only
 * end that thread.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                try {
                    try { Diagnostics.init(this); Diagnostics.e("CRASH", "${t.name}: ${e}") } catch (_: Throwable) {}
                    try {
                        val s = Store(this)
                        if (s.running) { s.running = false }
                        s.status = "حصلت مشكلة بسيطة وتم الإيقاف. افتح التطبيق وابدأ تاني"
                        s.finishSession()
                    } catch (_: Throwable) {}
                    if (t.name == "main") {
                        android.os.Process.killProcess(android.os.Process.myPid())
                        return@setDefaultUncaughtExceptionHandler
                    }
                } catch (_: Throwable) {
                    try { previous?.uncaughtException(t, e) } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
        // فحص التحديث التلقائي: بيشتغل مع أي إقلاع للتطبيق أو الخدمة، ومخنوق لمرة كل ٦ ساعات
        try { UpdateChecker.autoCheck(this) } catch (_: Throwable) {}
        // عدّاد تثبيت مجهول: مرة واحدة لكل تثبيت، من غير أي بيانات شخصية، وفشله مبيأثرش على البوت
        try { Telemetry.firstRun(this) } catch (_: Throwable) {}
    }
}

package com.ironlogic.veyra

import android.app.Application
import android.content.Intent
import com.ironlogic.veyra.data.CrashLog
import com.ironlogic.veyra.data.Trace

class VeyraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before anything else, so that a crash during startup is caught too.
        CrashLog.install(this, Intent(this, CrashActivity::class.java))
        Trace.add("App started")
    }
}

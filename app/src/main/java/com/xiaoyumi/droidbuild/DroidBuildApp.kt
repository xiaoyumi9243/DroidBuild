package com.xiaoyumi.droidbuild

import android.app.Application
import com.xiaoyumi.droidbuild.core.EnvManager
import com.xiaoyumi.droidbuild.data.Prefs

class DroidBuildApp : Application() {
    lateinit var prefs: Prefs
        private set

    /** The environment currently in use; every subsystem resolves paths through it. */
    lateinit var envManager: EnvManager
        private set

    /** Stack trace of the previous crash, shown once on the next launch. */
    var lastCrash: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        lastCrash = runCatching {
            val log = java.io.File(filesDir, "crash.log")
            if (log.exists() && log.length() > 0) {
                val text = log.readText().takeLast(4000)
                log.delete()
                text
            } else null
        }.getOrNull()
        prefs = Prefs(this)
        I18n.init(this, prefs)
        envManager = EnvManager(this, prefs.activeEnvId())
    }

    /**
     * Writes any uncaught crash to files/crash.log so a random 闪退 leaves a readable trace
     * (visible from the built-in terminal or via file browser) instead of vanishing.
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val text = buildString {
                    append("time: ").append(java.util.Date()).append("\n")
                    append("thread: ").append(thread.name).append("\n")
                    append(android.util.Log.getStackTraceString(error))
                    append("\n\n")
                }
                java.io.File(filesDir, "crash.log").appendText(text)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Points all subsystems at [id] (idempotent). */
    fun useEnvironment(id: String) {
        if (envManager.id != id) envManager = EnvManager(this, id)
    }
}

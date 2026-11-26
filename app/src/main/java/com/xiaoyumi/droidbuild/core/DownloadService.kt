package com.xiaoyumi.droidbuild.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.xiaoyumi.droidbuild.DroidBuildApp
import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.data.EnvConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Foreground service that runs [EnvInstaller] and publishes progress for the UI. */
class DownloadService : Service() {

    companion object {
        const val CHANNEL = "droidbuild_install"
        const val EXTRA_CFG = "cfg"
        val state = MutableStateFlow<InstallUiState>(InstallUiState.Idle)
        // Streaming command-line log shown in the install console.
        val logs = MutableStateFlow("")

        fun appendLog(line: String) {
            logs.value = logs.value + line + "\n"
        }

        fun start(context: Context, cfg: EnvConfig) {
            // Mark the active environment as installing before the process can be killed;
            // a surviving marker at next launch means the toolchain download was interrupted.
            (context.applicationContext as? DroidBuildApp)?.let { app ->
                app.prefs.setInstallInProgress(app.prefs.activeEnvId(), true)
            }
            val intent = Intent(context, DownloadService::class.java)
            intent.putExtra(EXTRA_CFG, cfg)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent)
            else context.startService(intent)
        }
    }

    sealed class InstallUiState {
        data object Idle : InstallUiState()
        data object Running : InstallUiState()
        data class Update(val stage: String, val item: String, val fraction: Float) : InstallUiState()
        data object Done : InstallUiState()
        data class Failed(val message: String) : InstallUiState()
    }

    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(101, buildNotification(I18n.s(R.string.install_notification_preparing)))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val cfg = intent?.getSerializableExtra(EXTRA_CFG) as? EnvConfig ?: EnvConfig()
        state.value = InstallUiState.Running
        logs.value = ""
        appendLog("$ DroidBuild environment setup")
        val manager = (application as DroidBuildApp).envManager
        val installer = EnvInstaller(manager)

        // Keep the CPU alive while the app is backgrounded during the install.
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DroidBuild:install")
        wakeLock = lock
        lock.acquire(30 * 60 * 1000L)

        job = CoroutineScope(Dispatchers.IO).launch {
            try {
                installer.run(cfg) { ev ->
                    when (ev) {
                        is InstallEvent.Stage -> {
                            state.value = InstallUiState.Update(ev.message, "", 0f)
                            notify(ev.message)
                            appendLog("\n# ${ev.message}")
                        }
                        is InstallEvent.Progress ->
                            state.value = InstallUiState.Update(currentStage(), ev.item, ev.fraction)
                        is InstallEvent.Log -> appendLog(ev.line)
                    }
                }
                appendLog(I18n.s(R.string.install_log_complete))
                state.value = InstallUiState.Done
            } catch (t: Throwable) {
                appendLog(I18n.s(R.string.install_log_failed, t.message ?: I18n.s(R.string.install_error_unknown)))
                state.value = InstallUiState.Failed(t.message ?: I18n.s(R.string.install_error_failed))
            } finally {
                try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Throwable) {}
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun currentStage(): String =
        (state.value as? InstallUiState.Update)?.stage ?: I18n.s(R.string.install_state_installing)

    private fun notify(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(101, buildNotification(text))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL,
                I18n.s(R.string.install_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setContentTitle("DroidBuild")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .build()
    }
}

package com.personal.aiassistant.agent.proactive.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.agent.proactive.workers.ProactiveWorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Optional low-priority foreground service that keeps Pulse alive after the user swipes it from
 * recents. On many Chinese OEM ROMs swiping a task kills alarms/WorkManager until the app is
 * opened again; this guard keeps the process warm and re-arms alarms if the task is removed.
 * Users can turn it off in Settings at any time.
 */
class ProactiveGuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        running = true
        NotificationHelper.ensureChannels(this)
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NotificationHelper.GUARD_NOTIFICATION_ID,
                NotificationHelper.buildGuardNotification(this),
                type
            )
        } catch (e: Exception) {
            running = false
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        NotificationHelper.notifyGuard(this)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as? AssistantApplication
        if (app != null) {
            scope.launch {
                runCatching { app.container.reminderRepository.rescheduleAll() }
                runCatching { app.container.watchRepository.rescheduleAll() }
                runCatching { ProactiveWorkScheduler.scheduleAll(app) }
            }
            scope.launch {
                runCatching {
                    if (app.container.settingsRepository.isGuardEnabled()) {
                        val restart = Intent(applicationContext, ProactiveGuardService::class.java)
                        val pi = PendingIntent.getService(
                            applicationContext,
                            RESTART_REQUEST_CODE,
                            restart,
                            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                        )
                        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                        alarmManager.set(
                            AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            SystemClock.elapsedRealtime() + 2_500L,
                            pi
                        )
                    }
                }
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.personal.aiassistant.action.STOP_GUARD"
        private const val RESTART_REQUEST_CODE = 1001

        @Volatile
        var running: Boolean = false
            private set

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, ProactiveGuardService::class.java)
                )
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, ProactiveGuardService::class.java)
                )
            }
        }

        fun sync(context: Context, enabled: Boolean) {
            if (enabled) start(context) else stop(context)
        }
    }
}

package com.checkit.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.checkit.domain.sprint.SprintManager
import com.checkit.domain.sprint.SprintState
import com.checkit.shared.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.Locale

class SprintForegroundService : Service(), KoinComponent {
    private val sprintManager: SprintManager by inject()
    private val notificationManager: NotificationManager? by lazy {
        getSystemService(NotificationManager::class.java)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastNotificationKey: NotificationKey? = null

    companion object {
        private const val CHANNEL_ID = "sprint_timer_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, SprintForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SprintForegroundService::class.java)
            context.stopService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        
        sprintManager.state
            .onEach { state ->
                android.util.Log.d("SprintService", "State update: $state")
                when (state) {
                    is SprintState.Running -> {
                        updateNotification(state, isPaused = false)
                    }
                    is SprintState.Paused -> {
                        updateNotification(state.runningState, isPaused = true)
                    }
                    is SprintState.Finished, SprintState.Idle -> {
                        android.util.Log.d("SprintService", "Stopping service")
                        lastNotificationKey = null
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }.launchIn(serviceScope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d("SprintService", "onStartCommand")
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    /**
     * Re-posts only when the notification content changes or the user dismissed
     * the ongoing notification. The sprint state still ticks every second even
     * though the chronometer handles the visible countdown.
     */
    private fun updateNotification(state: SprintState.Running, isPaused: Boolean) {
        val key = NotificationKey(
            isPaused = isPaused,
            description = state.description,
            endsAtEpochMillis = state.endsAtEpochMillis,
            isBreak = state.isBreak,
            remainingSecondsAtPause = if (isPaused) state.remainingSeconds else null
        )
        if (key == lastNotificationKey && isNotificationVisible()) return

        startForeground(NOTIFICATION_ID, createNotification(state, isPaused))
        lastNotificationKey = key
    }

    private fun isNotificationVisible(): Boolean {
        val manager = notificationManager ?: return true
        return runCatching {
            manager.activeNotifications.any { it.id == NOTIFICATION_ID }
        }.getOrDefault(true)
    }

    private data class NotificationKey(
        val isPaused: Boolean,
        val description: String,
        val endsAtEpochMillis: Long,
        val isBreak: Boolean,
        val remainingSecondsAtPause: Int?
    )

    private fun createNotification(state: SprintState.Running, isPaused: Boolean): Notification {
        val headline = when {
            isPaused -> "Paused"
            state.isBreak -> "Short Break"
            else -> "Focusing"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.bolt_24px)
            .setContentTitle(headline)
            .setContentText(state.description)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (isPaused) {
            val minutes = state.remainingSeconds / 60
            val seconds = state.remainingSeconds % 60
            builder.setSubText(String.format(Locale.US, "%02d:%02d remaining", minutes, seconds))
            builder.setUsesChronometer(false)
            
            builder.addAction(
                NotificationCompat.Action.Builder(
                    null, "Resume",
                    getPendingActionIntent(SprintActionReceiver.ACTION_RESUME)
                ).build()
            )
        } else {
            builder.setSubText(if (state.isBreak) "Take a breather" else "In progress")
            builder.setUsesChronometer(true)
            builder.setChronometerCountDown(true)
            builder.setWhen(state.endsAtEpochMillis)

            builder.addAction(
                NotificationCompat.Action.Builder(
                    null, "Pause",
                    getPendingActionIntent(SprintActionReceiver.ACTION_PAUSE)
                ).build()
            )
        }
        
        builder.addAction(
            NotificationCompat.Action.Builder(
                null, "Stop",
                getPendingActionIntent(SprintActionReceiver.ACTION_STOP)
            ).build()
        )
        
        val intent = Intent().setClassName(packageName, "com.checkit.MainActivity").apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        
        builder.setContentIntent(PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ))

        return builder.build()
    }

    private fun getPendingActionIntent(action: String): PendingIntent {
        val intent = Intent(this, SprintActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            this, action.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sprint Timer",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Shows active focus timer"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }
}

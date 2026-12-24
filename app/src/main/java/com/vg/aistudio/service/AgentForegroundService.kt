package com.vg.aistudio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.vg.aistudio.data.SecureStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** A user-started foreground service that keeps agent task status visible. */
class AgentForegroundService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != ACTION_STOP) {
            intent?.getStringExtra(EXTRA_STATUS)?.let { newStatus ->
                currentStatus.value = normalizeStatus(newStatus)
            }
        }

        return try {
            ensureNotificationChannel()
            val notification = createNotification(currentStatus.value)
            val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)

            if (action == ACTION_STOP) {
                currentStatus.value = CANCELLED_STATUS
                mutableCancellationEvents.tryEmit(Unit)
                stopForegroundAndSelf(startId)
                START_NOT_STICKY
            } else {
                acquireWakeLockIfEnabled()
                if (action == ACTION_UPDATE) {
                    updateForegroundNotification()
                }
                START_STICKY
            }
        } catch (_: Exception) {
            releaseWakeLock()
            stopForegroundSafely()
            stopSelfResult(startId)
            START_NOT_STICKY
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLockIfEnabled() {
        val keepAlive = try {
            SecureStore(applicationContext).getKeepAlive()
        } catch (_: Exception) {
            true
        }
        if (!keepAlive) {
            releaseWakeLock()
            return
        }

        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val lock = wakeLock ?: powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "$packageName:AgentForegroundService"
            ).also { wakeLock = it }
            if (lock.isHeld) lock.release()
            lock.acquire(WAKE_LOCK_TIMEOUT_MS)
        } catch (_: Exception) {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        try {
            if (lock.isHeld) lock.release()
        } catch (_: Exception) {
            // Releasing an already-expired or revoked lock must not crash service shutdown.
        } finally {
            wakeLock = null
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        NOTIFICATION_CHANNEL_ID,
                        NOTIFICATION_CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows the current VG AI Studio agent task status"
                        setShowBadge(false)
                    }
                )
            }
        } catch (_: Exception) {
            // Foreground startup handles any resulting notification/channel failure gracefully.
        }
    }

    private fun createNotification(status: String): Notification {
        val stopIntent = Intent(this, AgentForegroundService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_PENDING_INTENT_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle(NOTIFICATION_TITLE)
            .setContentText(status)
            .setStyle(NotificationCompat.BigTextStyle().bigText(status))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_media_pause,
                    STOP_ACTION_LABEL,
                    stopPendingIntent
                ).build()
            )
            .build()
    }

    private fun updateForegroundNotification() {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.notify(NOTIFICATION_ID, createNotification(currentStatus.value))
        } catch (_: Exception) {
            // Notification update failures do not terminate an otherwise valid foreground service.
        }
    }

    private fun stopForegroundAndSelf(startId: Int) {
        releaseWakeLock()
        stopForegroundSafely()
        stopSelfResult(startId)
    }

    private fun stopForegroundSafely() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
            try {
                @Suppress("DEPRECATION")
                stopForeground(true)
            } catch (_: Exception) {
                // Service teardown must remain safe even when the platform rejects the request.
            }
        }
    }

    companion object {
        const val ACTION_START: String = "com.vg.aistudio.service.action.START"
        const val ACTION_UPDATE: String = "com.vg.aistudio.service.action.UPDATE"
        const val ACTION_STOP: String = "com.vg.aistudio.service.action.STOP"

        private const val EXTRA_STATUS = "com.vg.aistudio.service.extra.STATUS"
        private const val NOTIFICATION_CHANNEL_ID = "vg_agent_foreground"
        private const val NOTIFICATION_CHANNEL_NAME = "Agent activity"
        private const val NOTIFICATION_ID = 4107
        private const val STOP_PENDING_INTENT_REQUEST_CODE = 4108
        private const val NOTIFICATION_TITLE = "VG AI Studio agent"
        private const val STOP_ACTION_LABEL = "Stop / Cancel"
        private const val DEFAULT_STATUS = "Agent is running"
        private const val CANCELLED_STATUS = "Agent cancelled"
        private const val MAX_STATUS_LENGTH = 240
        private const val WAKE_LOCK_TIMEOUT_MS = 5 * 60 * 60 * 1000L

        private val currentStatus = MutableStateFlow(DEFAULT_STATUS)
        private val mutableCancellationEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Latest task text, also updated immediately when [update] is accepted. */
        val status: StateFlow<String> = currentStatus.asStateFlow()

        /** Emits when the user presses Stop / Cancel in the foreground notification. */
        val cancellationEvents: SharedFlow<Unit> = mutableCancellationEvents.asSharedFlow()

        /** Requests that the operating system start this foreground service. */
        @JvmStatic
        fun start(context: Context, status: String): Boolean =
            dispatch(context, ACTION_START, status)

        /** Requests a status change, starting the service if it is not already running. */
        @JvmStatic
        fun update(context: Context, status: String): Boolean =
            dispatch(context, ACTION_UPDATE, status)

        /** Requests foreground removal and service shutdown. */
        @JvmStatic
        fun stop(context: Context): Boolean = dispatch(context, ACTION_STOP, null)

        private fun dispatch(context: Context, action: String, status: String?): Boolean {
            return try {
                val appContext = context.applicationContext ?: context
                val intent = Intent(appContext, AgentForegroundService::class.java).setAction(action)
                if (status != null) intent.putExtra(EXTRA_STATUS, normalizeStatus(status))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appContext.startForegroundService(intent)
                } else {
                    appContext.startService(intent)
                }
                if (action != ACTION_STOP && status != null) {
                    currentStatus.value = normalizeStatus(status)
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun normalizeStatus(status: String): String =
            status.trim().ifEmpty { DEFAULT_STATUS }.take(MAX_STATUS_LENGTH)
    }
}

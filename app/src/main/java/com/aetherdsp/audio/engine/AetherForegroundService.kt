package com.aetherdsp.audio.engine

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aetherdsp.audio.AetherApp
import com.aetherdsp.audio.MainActivity
import com.aetherdsp.audio.R
import com.aetherdsp.audio.nativebridge.VocalFocusMode
import kotlin.math.roundToInt

/**
 * Persistent lightweight foreground service keeping AetherDSP's system-wide audio engine
 * active across all apps. Uses direct NotificationManager updates for zero-overhead status
 * refreshes instead of repeatedly invoking startForegroundService() on slider movements.
 */
class AetherForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel(this)
        (application as AetherApp).engine.start()
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = (application as AetherApp).engine
        when (intent?.action) {
            ACTION_TOGGLE_POWER -> engine.toggleMasterPower()
            ACTION_CYCLE_MODE -> engine.cycleSoundMode()
            ACTION_STOP_SERVICE -> {
                isRunning = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification(this, engine)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "aetherdsp_engine_channel"
        private const val NOTIFICATION_ID = 4096
        const val ACTION_TOGGLE_POWER = "com.aetherdsp.audio.action.TOGGLE_POWER"
        const val ACTION_CYCLE_MODE = "com.aetherdsp.audio.action.CYCLE_MODE"
        const val ACTION_REFRESH = "com.aetherdsp.audio.action.REFRESH"
        const val ACTION_STOP_SERVICE = "com.aetherdsp.audio.action.STOP"

        @Volatile
        private var isRunning: Boolean = false

        @Volatile
        private var lastRenderedSummary: String = ""

        fun startOrUpdate(context: Context) {
            if (isRunning) {
                updateNotificationQuietly(context)
                return
            }
            val intent = Intent(context, AetherForegroundService::class.java).apply {
                action = ACTION_REFRESH
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        /**
         * Lightweight notification refresh — NEVER calls startForegroundService() during
         * slider dragging, and skips redundant IPC when the summary text hasn't changed.
         */
        fun updateNotificationQuietly(context: Context) {
            if (!isRunning) return
            val app = context.applicationContext as? AetherApp ?: return
            val summary = computeSummary(app.engine)
            if (summary == lastRenderedSummary) return
            lastRenderedSummary = summary

            runCatching {
                val mgr = context.getSystemService(NotificationManager::class.java)
                mgr.notify(NOTIFICATION_ID, buildNotification(context, app.engine))
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, AetherForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }

        private fun computeSummary(engine: AetherEngineController): String {
            val p = engine.activeProfile.value
            val d = engine.activeDevice.value
            return "${p.masterEnabled}|${p.soundMode}|${p.vocalFocusMode}|${p.volumeBoostDb.roundToInt()}|${d.deviceName}"
        }

        private fun createNotificationChannel(context: Context) {
            val mgr = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AetherDSP Audio Engine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps system-wide Rust sound tuning active across all apps"
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }

        private fun buildNotification(context: Context, engine: AetherEngineController): Notification {
            createNotificationChannel(context)
            val profile = engine.activeProfile.value
            val device = engine.activeDevice.value
            val statusText = if (profile.masterEnabled) {
                val boostTag = if (profile.volumeBoostDb > 0.5f) {
                    " • +${profile.volumeBoostDb.roundToInt()}dB"
                } else {
                    ""
                }
                val vocalTag = if (profile.vocalFocusMode != VocalFocusMode.BALANCED) {
                    " • ${profile.vocalFocusMode.displayName}"
                } else {
                    ""
                }
                "${profile.soundMode.displayName} • ${device.deviceName}$vocalTag$boostTag"
            } else {
                "Bypassed • ${device.deviceName}"
            }

            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val toggleIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, AetherForegroundService::class.java).apply {
                    action = ACTION_TOGGLE_POWER
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val cycleModeIntent = PendingIntent.getService(
                context,
                2,
                Intent(context, AetherForegroundService::class.java).apply {
                    action = ACTION_CYCLE_MODE
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val toggleLabel = if (profile.masterEnabled) "Bypass" else "Enable"

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(if (profile.masterEnabled) "AetherDSP Active" else "AetherDSP Paused")
                .setContentText(statusText)
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .addAction(0, toggleLabel, toggleIntent)
                .addAction(0, "Next Mode", cycleModeIntent)
                .build()
        }
    }
}

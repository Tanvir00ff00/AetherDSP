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
import kotlin.math.roundToInt

/**
 * Lightweight persistent foreground service keeping AetherDSP's system-wide audio engine
 * alive across all music, video, browser, and gaming apps.
 */
class AetherForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        (application as AetherApp).engine.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = (application as AetherApp).engine
        when (intent?.action) {
            ACTION_TOGGLE_POWER -> {
                engine.toggleMasterPower()
            }
            ACTION_STOP_SERVICE -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification(engine)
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

    private fun buildNotification(engine: AetherEngineController): Notification {
        val profile = engine.activeProfile.value
        val device = engine.activeDevice.value
        val statusText = if (profile.masterEnabled) {
            val boostTag = if (profile.volumeBoostDb > 0.5f) {
                " • +${profile.volumeBoostDb.roundToInt()}dB Vol"
            } else {
                ""
            }
            "${profile.soundMode.displayName} • ${device.deviceName}$boostTag"
        } else {
            "Bypassed • ${device.deviceName}"
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AetherForegroundService::class.java).apply {
                action = ACTION_TOGGLE_POWER
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleLabel = if (profile.masterEnabled) "Bypass" else "Enable DSP"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (profile.masterEnabled) "AetherDSP Active" else "AetherDSP Paused")
            .setContentText(statusText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, toggleLabel, toggleIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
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

    companion object {
        private const val CHANNEL_ID = "aetherdsp_engine_channel"
        private const val NOTIFICATION_ID = 4096
        const val ACTION_TOGGLE_POWER = "com.aetherdsp.audio.action.TOGGLE_POWER"
        const val ACTION_REFRESH = "com.aetherdsp.audio.action.REFRESH"
        const val ACTION_STOP_SERVICE = "com.aetherdsp.audio.action.STOP"

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, AetherForegroundService::class.java).apply {
                action = ACTION_REFRESH
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun notifyStateChanged(context: Context) {
            startOrUpdate(context)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AetherForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}

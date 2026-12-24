package com.aetherdsp.audio.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import com.aetherdsp.audio.AetherApp

/**
 * Listens for Android media apps opening and closing audio effect sessions
 * (Spotify, YouTube Music, VLC, Poweramp, etc.) and optional boot auto-start.
 */
class AudioSessionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? AetherApp ?: return
        val engine = app.engine

        when (intent.action) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                val sessionId = intent.getIntExtra(
                    AudioEffect.EXTRA_AUDIO_SESSION,
                    AudioEffect.ERROR_BAD_VALUE
                )
                val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "Media App"
                if (sessionId > 0) {
                    engine.start()
                    engine.onAppSessionOpened(sessionId, pkg)
                }
            }

            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                val sessionId = intent.getIntExtra(
                    AudioEffect.EXTRA_AUDIO_SESSION,
                    AudioEffect.ERROR_BAD_VALUE
                )
                if (sessionId > 0) {
                    engine.onAppSessionClosed(sessionId)
                }
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                val settings = engine.repository.loadSettings()
                if (settings.startOnBoot) {
                    engine.start()
                    if (settings.keepForegroundServiceAlive) {
                        AetherForegroundService.startOrUpdate(context)
                    }
                }
            }
        }
    }
}

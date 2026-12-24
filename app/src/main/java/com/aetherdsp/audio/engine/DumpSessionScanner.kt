package com.aetherdsp.audio.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

data class DiscoveredAudioSession(
    val sessionId: Int,
    val packageName: String
)

/**
 * Optional enhanced session discovery (same technique used by Wavelet & Poweramp Equalizer).
 *
 * When the user grants `android.permission.DUMP` via ADB or Shizuku:
 *   `adb shell pm grant com.aetherdsp.audio android.permission.DUMP`
 * AetherDSP can discover active playback audio sessions even from apps that never broadcast
 * `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` (such as Chrome, TikTok, Instagram, and YouTube).
 */
class DumpSessionScanner(private val context: Context) {

    fun isDumpPermissionGranted(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.DUMP) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun scanActiveSessions(): List<DiscoveredAudioSession> {
        if (!isDumpPermissionGranted()) return emptyList()

        return runCatching {
            val process = ProcessBuilder("dumpsys", "media.audio_flinger")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
            parseAudioFlingerTracks(output)
        }.getOrDefault(emptyList())
    }

    private fun parseAudioFlingerTracks(dump: String): List<DiscoveredAudioSession> {
        val found = LinkedHashMap<Int, String>()
        // Match active AudioFlinger track rows containing sessionId and client uid/pid
        // Typical AOSP formats include: "session=123 ... uid=10234" or tabular track rows with "yes" active flag
        val kvRegex = Regex("""session(?:Id)?[=:\s]+(\d+).*?(?:uid|clientUid)[=:\s]+(\d+)""", RegexOption.IGNORE_CASE)
        val lines = dump.lineSequence()

        var inTracksSection = false
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.contains("Tracks of which", ignoreCase = true) ||
                line.contains("Active tracks", ignoreCase = true)
            ) {
                inTracksSection = true
                continue
            }
            if (inTracksSection && line.isEmpty()) {
                inTracksSection = false
                continue
            }

            // 1. Key-value format (Android 12-16)
            kvRegex.find(line)?.let { match ->
                val sessionId = match.groupValues[1].toIntOrNull() ?: 0
                val uid = match.groupValues[2].toIntOrNull() ?: -1
                if (sessionId > 0 && uid >= 10000) {
                    val pkg = resolvePackageForUid(uid)
                    if (pkg != null && pkg != context.packageName) {
                        found[sessionId] = pkg
                    }
                }
            }

            // 2. Classic tabular AudioFlinger track line: "... yes  <session> ..."
            if (inTracksSection && line.contains(" yes ")) {
                val tokens = line.split(Regex("\\s+"))
                // Search for a valid UID (>=10000) and small positive session ID in active row
                val uid = tokens.firstOrNull { (it.toIntOrNull() ?: 0) >= 10000 }?.toIntOrNull()
                if (uid != null) {
                    val pkg = resolvePackageForUid(uid)
                    val yesIdx = tokens.indexOf("yes")
                    val candidateSession = tokens.drop(yesIdx + 1)
                        .mapNotNull { it.toIntOrNull() }
                        .firstOrNull { it in 1..99999 && it != uid }
                    if (pkg != null && pkg != context.packageName && candidateSession != null) {
                        found[candidateSession] = pkg
                    }
                }
            }
        }

        return found.entries.map { (id, pkg) -> DiscoveredAudioSession(id, pkg) }
    }

    private fun resolvePackageForUid(uid: Int): String? {
        return runCatching {
            context.packageManager.getPackagesForUid(uid)?.firstOrNull()
        }.getOrNull()
    }
}

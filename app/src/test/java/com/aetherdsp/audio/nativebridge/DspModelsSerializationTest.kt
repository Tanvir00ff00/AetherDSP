package com.aetherdsp.audio.nativebridge

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspModelsSerializationTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun soundProfileRoundTripsWithRustSnakeCaseSchema() {
        val original = SoundProfile(
            id = "bt_sony",
            name = "Sony WH-1000XM5",
            outputMode = OutputMode.BLUETOOTH,
            soundMode = SoundMode.CINEMA,
            vocalFocusMode = VocalFocusMode.VOCAL_BOOST,
            vocalLevelDb = 4.5f,
            instrumentalLevelDb = -3.0f,
            deHarshness = 0.4f,
            nightMode = true,
            studioMasterMode = true,
            headphoneModelId = "sony_wh1000xm5",
            volumeBoostDb = 12.5f,
            volumeLeveler = true,
            reverbSpace = ReverbSpace.CONCERT_HALL,
            parametricBands = listOf(
                ParametricBand(
                    id = 1,
                    enabled = true,
                    filterType = FilterType.LOW_SHELF,
                    frequency = 95.0,
                    gainDb = 4.5,
                    q = 0.71
                )
            )
        )

        val encoded = json.encodeToString(original)
        assertTrue(encoded.contains("\"output_mode\":\"bluetooth\""))
        assertTrue(encoded.contains("\"sound_mode\":\"cinema\""))
        assertTrue(encoded.contains("\"vocal_focus_mode\":\"vocal_boost\""))
        assertTrue(encoded.contains("\"studio_master_mode\":true"))
        assertTrue(encoded.contains("\"headphone_model_id\":\"sony_wh1000xm5\""))
        assertTrue(encoded.contains("\"reverb_space\":\"concert_hall\""))
        assertTrue(encoded.contains("\"filter_type\":\"low_shelf\""))

        val decoded = json.decodeFromString<SoundProfile>(encoded)
        assertEquals(original, decoded)
    }
}

package com.aetherdsp.audio

import android.app.Application
import com.aetherdsp.audio.engine.AetherEngineController

class AetherApp : Application() {
    lateinit var engine: AetherEngineController
        private set

    override fun onCreate() {
        super.onCreate()
        engine = AetherEngineController(this)
        engine.start()
    }
}

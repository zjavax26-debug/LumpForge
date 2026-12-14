package com.lumpforge.addon.libadlmidi

import android.app.Activity
import android.os.Bundle

/** Invisible process wake-up bridge for OEMs that reject cold service binding. */
class EngineWakeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}

package com.lumpforge.addon.fluidsynth

import android.app.Activity
import android.os.Bundle

/**
 * Invisible, launcher-less activity. LumpForge opens it explicitly before retrying
 * the service binding, allowing OEM process-start managers to bring this package up.
 *
 * It has no intent filter, so it is not shown in the app drawer, and it displays no UI.
 */
class EngineWakeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Theme.NoDisplay requires finishing before onResume() completes.
        finish()
    }
}

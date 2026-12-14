package com.lumpforge.addon.tinysoundfont
import android.app.Activity
import android.os.Bundle
/** Invisible launcher-less activity used only to wake the companion process. */
class EngineWakeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); finish() }
}

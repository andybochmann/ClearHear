package com.clearhear.app

import android.content.Context

/**
 * Persists user settings across app restarts. Loaded once at app start
 * (see [ClearHearApp]); saved by the UI whenever a control changes.
 */
object Prefs {
    private const val NAME = "clearhear"

    fun load(context: Context) {
        val p = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        RelayController.gain.value = p.getFloat("gain", 1f)
        RelayController.voiceBoost.value = p.getBoolean("voiceBoost", false)
        RelayController.gateThresholdDb.value = p.getFloat("gateThresholdDb", -42f)
        RelayController.presenceBoostDb.value = p.getFloat("presenceBoostDb", 6f)
    }

    fun save(context: Context) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putFloat("gain", RelayController.gain.value)
            .putBoolean("voiceBoost", RelayController.voiceBoost.value)
            .putFloat("gateThresholdDb", RelayController.gateThresholdDb.value)
            .putFloat("presenceBoostDb", RelayController.presenceBoostDb.value)
            .apply()
    }
}

package com.clearhear.app

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Current status of the relay, published by [AudioRelayService] and observed by the UI.
 */
data class RelayState(
    val isRunning: Boolean = false,
    val outputDevice: String? = null,
    val outputType: OutputType? = null,
    val message: String? = null,
)

/** How the audio is leaving the phone — determines how much latency the link adds. */
enum class OutputType {
    LE_AUDIO,   // low latency
    A2DP,       // classic Bluetooth, adds ~100-200 ms
    WIRED,      // wired or USB, near-zero link latency
}

/**
 * Shared state between the UI and the audio service.
 *
 * The UI writes [gain] / [voiceBoost]; the audio thread reads them every buffer,
 * so slider and switch changes take effect immediately without restarting the relay.
 */
object RelayController {
    /** Software gain multiplier applied to the mic signal (1.0 = unity). */
    val gain = MutableStateFlow(1.0f)

    /** When true, speech-enhancement processing is applied. */
    val voiceBoost = MutableStateFlow(false)

    /** Noise-gate threshold in dBFS; higher mutes more background noise. */
    val gateThresholdDb = MutableStateFlow(-42f)

    /** Presence EQ boost (dB) applied around 3 kHz for speech clarity. */
    val presenceBoostDb = MutableStateFlow(6f)

    val state = MutableStateFlow(RelayState())
}

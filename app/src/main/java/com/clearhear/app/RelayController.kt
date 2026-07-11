package com.clearhear.app

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Current status of the relay, published by [AudioRelayService] and observed by the UI.
 */
data class RelayState(
    val isRunning: Boolean = false,
    val outputDevice: String? = null,
    val message: String? = null,
)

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

    val state = MutableStateFlow(RelayState())
}

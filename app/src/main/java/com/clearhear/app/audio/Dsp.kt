package com.clearhear.app.audio

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Standard RBJ audio-cookbook biquad filter (transposed direct form II).
 */
class Biquad private constructor(
    private val b0: Float,
    private val b1: Float,
    private val b2: Float,
    private val a1: Float,
    private val a2: Float,
) {
    private var z1 = 0f
    private var z2 = 0f

    fun process(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun reset() {
        z1 = 0f
        z2 = 0f
    }

    companion object {
        /** High-pass filter: removes rumble/HVAC noise below [freqHz]. */
        fun highPass(sampleRate: Int, freqHz: Float, q: Float): Biquad {
            val w0 = 2.0 * Math.PI * freqHz / sampleRate
            val cosW0 = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q)).toFloat()
            val a0 = 1f + alpha
            return Biquad(
                b0 = (1f + cosW0) / 2f / a0,
                b1 = -(1f + cosW0) / a0,
                b2 = (1f + cosW0) / 2f / a0,
                a1 = -2f * cosW0 / a0,
                a2 = (1f - alpha) / a0,
            )
        }

        /** Peaking EQ: boosts intelligibility band around [freqHz] by [gainDb]. */
        fun peaking(sampleRate: Int, freqHz: Float, q: Float, gainDb: Float): Biquad {
            val amp = 10f.pow(gainDb / 40f)
            val w0 = 2.0 * Math.PI * freqHz / sampleRate
            val cosW0 = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q)).toFloat()
            val a0 = 1f + alpha / amp
            return Biquad(
                b0 = (1f + alpha * amp) / a0,
                b1 = -2f * cosW0 / a0,
                b2 = (1f - alpha * amp) / a0,
                a1 = -2f * cosW0 / a0,
                a2 = (1f - alpha / amp) / a0,
            )
        }
    }
}

/**
 * Downward expander ("noise gate"): attenuates the signal when its envelope
 * falls below a threshold, which suppresses steady background noise between
 * words while leaving speech untouched.
 */
class NoiseGate(sampleRate: Int) {
    private val attackCoeff = exp(-1f / (0.005f * sampleRate))   // 5 ms envelope attack
    private val releaseCoeff = exp(-1f / (0.120f * sampleRate))  // 120 ms envelope release
    private val gainSmooth = 1f - exp(-1f / (0.020f * sampleRate)) // ~20 ms gain smoothing

    var thresholdDb: Float = -42f
        set(value) {
            field = value
            thresholdLinear = 10f.pow(value / 20f)
        }
    private var thresholdLinear = 10f.pow(-42f / 20f)

    private var envelope = 0f
    private var gateGain = 1f

    fun process(x: Float): Float {
        val level = abs(x)
        envelope = if (level > envelope) {
            attackCoeff * envelope + (1f - attackCoeff) * level
        } else {
            releaseCoeff * envelope + (1f - releaseCoeff) * level
        }
        val target = if (envelope >= thresholdLinear) {
            1f
        } else {
            val ratio = envelope / thresholdLinear
            ratio * ratio // ~2:1 expansion below threshold
        }
        gateGain += gainSmooth * (target - gateGain)
        return x * gateGain
    }

    fun reset() {
        envelope = 0f
        gateGain = 1f
    }
}

/**
 * Soft clipper: transparent below 0.9, smoothly saturates up to 1.0 so that
 * high gain settings distort gently instead of hard-clipping.
 */
fun softClip(x: Float): Float {
    val a = abs(x)
    if (a <= 0.9f) return x
    val clipped = 0.9f + 0.1f * tanh((a - 0.9f) / 0.1f)
    return if (x < 0) -clipped else clipped
}

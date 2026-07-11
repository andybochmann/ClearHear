package com.clearhear.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.util.Log
import com.clearhear.app.RelayController

/**
 * Captures audio from the phone's microphone and streams it to the given
 * output device (Bluetooth headphones) with adjustable gain and optional
 * voice-enhancement processing.
 *
 * Signal chain (voice boost ON):
 *   mic -> hardware NoiseSuppressor/AGC -> high-pass (140 Hz)
 *       -> presence EQ (+6 dB @ 3 kHz) -> noise gate -> gain -> soft clip -> headphones
 *
 * Signal chain (voice boost OFF):
 *   mic -> gain -> soft clip -> headphones
 */
class AudioEngine {

    @Volatile
    private var running = false
    private var thread: Thread? = null

    fun isRunning() = running

    @SuppressLint("MissingPermission") // RECORD_AUDIO is checked by the UI before the service starts
    fun start(outputDevice: AudioDeviceInfo, onError: (String) -> Unit) {
        if (running) return
        running = true
        thread = Thread({ runLoop(outputDevice, onError) }, "ClearHearAudio").also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join(1000)
        thread = null
    }

    @SuppressLint("MissingPermission")
    private fun runLoop(outputDevice: AudioDeviceInfo, onError: (String) -> Unit) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

        val sampleRate = 48_000
        val recordMinBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val trackMinBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (recordMinBuf <= 0 || trackMinBuf <= 0) {
            running = false
            onError("Audio format not supported on this device.")
            return
        }

        var record: AudioRecord? = null
        var track: AudioTrack? = null
        var noiseSuppressor: NoiseSuppressor? = null
        var agc: AutomaticGainControl? = null

        try {
            // VOICE_RECOGNITION gets a low-latency, lightly-processed capture path.
            record = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(recordMinBuf * 2)
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                onError("Could not open the microphone.")
                return
            }

            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = runCatching { NoiseSuppressor.create(record.audioSessionId) }.getOrNull()
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = runCatching { AutomaticGainControl.create(record.audioSessionId) }.getOrNull()
            }

            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                // The track buffer bounds output latency: keep it at the minimum.
                // (The record buffer stays oversized — that only guards against
                // overruns and adds no delay.)
                .setBufferSizeInBytes(trackMinBuf)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                onError("Could not open audio output.")
                return
            }
            track.preferredDevice = outputDevice

            val highPass = Biquad.highPass(sampleRate, 140f, 0.707f)
            var presenceDb = RelayController.presenceBoostDb.value
            var presence = Biquad.peaking(sampleRate, 3000f, 0.9f, presenceDb)
            val gate = NoiseGate(sampleRate)
            gate.thresholdDb = RelayController.gateThresholdDb.value

            val frame = ShortArray(480) // 10 ms at 48 kHz
            var effectsOn = false
            noiseSuppressor?.enabled = false
            agc?.enabled = false

            record.startRecording()
            track.play()

            while (running) {
                val n = record.read(frame, 0, frame.size)
                if (n <= 0) {
                    if (n < 0) {
                        onError("Microphone read failed ($n).")
                        break
                    }
                    continue
                }

                val voiceBoost = RelayController.voiceBoost.value
                if (voiceBoost != effectsOn) {
                    effectsOn = voiceBoost
                    noiseSuppressor?.enabled = voiceBoost
                    agc?.enabled = voiceBoost
                    highPass.reset()
                    presence.reset()
                    gate.reset()
                }
                gate.thresholdDb = RelayController.gateThresholdDb.value
                val newPresenceDb = RelayController.presenceBoostDb.value
                if (newPresenceDb != presenceDb) {
                    presenceDb = newPresenceDb
                    presence = Biquad.peaking(sampleRate, 3000f, 0.9f, presenceDb)
                }
                val gain = RelayController.gain.value

                for (i in 0 until n) {
                    var s = frame[i] / 32768f
                    if (voiceBoost) {
                        s = highPass.process(s)
                        s = presence.process(s)
                        s = gate.process(s)
                    }
                    s = softClip(s * gain)
                    frame[i] = (s * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }

                track.write(frame, 0, n)
            }
        } catch (t: Throwable) {
            Log.e("ClearHear", "Audio loop failed", t)
            onError("Audio error: ${t.message}")
        } finally {
            running = false
            runCatching { noiseSuppressor?.release() }
            runCatching { agc?.release() }
            runCatching {
                record?.let { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() }
                record?.release()
            }
            runCatching {
                track?.let { if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.stop() }
                track?.release()
            }
        }
    }
}

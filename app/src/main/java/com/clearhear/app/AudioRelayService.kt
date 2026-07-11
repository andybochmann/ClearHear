package com.clearhear.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.clearhear.app.audio.AudioEngine

/**
 * Foreground service that runs the mic -> Bluetooth relay while the app is
 * in the background or the screen is off.
 */
class AudioRelayService : Service() {

    companion object {
        const val ACTION_START = "com.clearhear.app.START"
        const val ACTION_STOP = "com.clearhear.app.STOP"
        private const val CHANNEL_ID = "relay"
        private const val NOTIFICATION_ID = 1
    }

    private val engine = AudioEngine()
    private lateinit var audioManager: AudioManager
    private var deviceCallback: AudioDeviceCallback? = null
    private var currentDeviceId: Int? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopRelay(message = null)
            else -> startRelay()
        }
        return START_NOT_STICKY
    }

    private fun startRelay() {
        if (engine.isRunning()) return

        val device = findHeadphoneOutput()
        if (device == null) {
            // startForeground must still be called after startForegroundService,
            // even though we are about to stop again.
            startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.notif_no_device)))
            RelayController.state.value = RelayState(
                isRunning = false,
                message = getString(R.string.error_no_headphones),
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val deviceName = deviceLabel(device)
        startForeground(
            NOTIFICATION_ID,
            buildNotification(getString(R.string.notif_relaying, deviceName)),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )

        currentDeviceId = device.id
        engine.start(device) { errorMessage ->
            mainHandler.post { stopRelay(errorMessage) }
        }
        RelayController.state.value = RelayState(
            isRunning = true,
            outputDevice = deviceName,
            outputType = outputType(device),
        )
        registerDeviceCallback()
        RelayTileService.requestUpdate(this)
    }

    /**
     * Stops the relay. Also invoked when the headphones disconnect, so the
     * audio never falls back to the phone speaker (which would cause a
     * feedback loop with the microphone).
     */
    private fun stopRelay(message: String?) {
        unregisterDeviceCallback()
        engine.stop()
        currentDeviceId = null
        RelayController.state.value = RelayState(isRunning = false, message = message)
        RelayTileService.requestUpdate(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerDeviceCallback() {
        if (deviceCallback != null) return
        deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                val id = currentDeviceId ?: return
                if (removedDevices.any { it.id == id }) {
                    stopRelay(getString(R.string.error_disconnected))
                }
            }
        }.also { audioManager.registerAudioDeviceCallback(it, mainHandler) }
    }

    private fun unregisterDeviceCallback() {
        deviceCallback?.let { audioManager.unregisterAudioDeviceCallback(it) }
        deviceCallback = null
    }

    /**
     * Picks the best connected headphone output. Prefers LE Audio (what Pixel
     * Buds Pro 2 use on newer Pixels), then classic Bluetooth A2DP, then wired.
     */
    private fun findHeadphoneOutput(): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val priority = listOf(
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        )
        for (type in priority) {
            devices.firstOrNull { it.type == type }?.let { return it }
        }
        return null
    }

    private fun outputType(device: AudioDeviceInfo): OutputType = when (device.type) {
        AudioDeviceInfo.TYPE_BLE_HEADSET -> OutputType.LE_AUDIO
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> OutputType.A2DP
        else -> OutputType.WIRED
    }

    private fun deviceLabel(device: AudioDeviceInfo): String {
        val name = device.productName?.toString()?.trim()
        return if (name.isNullOrEmpty()) getString(R.string.device_generic) else name
    }

    private fun buildNotification(text: String): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )

        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, AudioRelayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.action_stop), stopIntent).build()
            )
            .build()
    }

    override fun onDestroy() {
        unregisterDeviceCallback()
        engine.stop()
        if (RelayController.state.value.isRunning) {
            RelayController.state.value = RelayState(isRunning = false)
            RelayTileService.requestUpdate(this)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

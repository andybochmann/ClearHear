package com.clearhear.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    companion object {
        /** Sent by the Quick Settings tile: start relaying as soon as the app opens. */
        const val ACTION_AUTO_START = "com.clearhear.app.AUTO_START"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_AUTO_START && hasAllPermissions(this)) {
            startRelay(this)
        }
        setContent {
            ClearHearTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }
}

@Composable
private fun ClearHearTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (darkTheme) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

private fun requiredPermissions(): Array<String> {
    val permissions = mutableListOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.BLUETOOTH_CONNECT,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        permissions += Manifest.permission.POST_NOTIFICATIONS
    }
    return permissions.toTypedArray()
}

private fun hasAllPermissions(context: Context): Boolean =
    requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

private fun startRelay(context: Context) {
    context.startForegroundService(
        Intent(context, AudioRelayService::class.java).setAction(AudioRelayService.ACTION_START)
    )
}

private fun stopRelay(context: Context) {
    context.startService(
        Intent(context, AudioRelayService::class.java).setAction(AudioRelayService.ACTION_STOP)
    )
}

@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val state by RelayController.state.collectAsStateWithLifecycle()
    val gain by RelayController.gain.collectAsStateWithLifecycle()
    val voiceBoost by RelayController.voiceBoost.collectAsStateWithLifecycle()
    val gateThresholdDb by RelayController.gateThresholdDb.collectAsStateWithLifecycle()
    val presenceBoostDb by RelayController.presenceBoostDb.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.RECORD_AUDIO] == true) {
            startRelay(context)
        } else {
            RelayController.state.value = RelayState(
                message = context.getString(R.string.error_mic_permission)
            )
        }
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            StatusCard(state)

            Button(
                onClick = {
                    if (state.isRunning) {
                        stopRelay(context)
                    } else {
                        val missing = requiredPermissions().filter {
                            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                        }
                        if (missing.isEmpty()) {
                            startRelay(context)
                        } else {
                            permissionLauncher.launch(missing.toTypedArray())
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                colors = if (state.isRunning) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(
                    text = stringResource(
                        if (state.isRunning) R.string.action_stop_listening else R.string.action_start_listening
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            Column {
                Text(
                    text = stringResource(R.string.label_volume, (gain * 100).roundToInt()),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = gain,
                    onValueChange = { RelayController.gain.value = it },
                    onValueChangeFinished = { Prefs.save(context) },
                    valueRange = 0f..4f,
                )
                Text(
                    text = stringResource(R.string.hint_volume),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.label_voice_boost),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.hint_voice_boost),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = voiceBoost,
                        onCheckedChange = {
                            RelayController.voiceBoost.value = it
                            Prefs.save(context)
                        },
                    )
                }
                if (voiceBoost) {
                    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                        Text(
                            text = stringResource(R.string.label_advanced),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.label_gate, gateThresholdDb.roundToInt()),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = gateThresholdDb,
                            onValueChange = { RelayController.gateThresholdDb.value = it },
                            onValueChangeFinished = { Prefs.save(context) },
                            valueRange = -70f..-20f,
                        )
                        Text(
                            text = stringResource(R.string.hint_gate),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.label_eq, presenceBoostDb.roundToInt()),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = presenceBoostDb,
                            onValueChange = { RelayController.presenceBoostDb.value = it },
                            onValueChangeFinished = { Prefs.save(context) },
                            valueRange = 0f..12f,
                        )
                        Text(
                            text = stringResource(R.string.hint_eq),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.hint_latency),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusCard(state: RelayState) {
    Card {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = when {
                    state.isRunning -> stringResource(R.string.status_running, state.outputDevice ?: "")
                    else -> stringResource(R.string.status_idle)
                },
                style = MaterialTheme.typography.titleSmall,
            )
            state.outputType?.takeIf { state.isRunning }?.let { type ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        when (type) {
                            OutputType.LE_AUDIO -> R.string.output_le_audio
                            OutputType.A2DP -> R.string.output_a2dp
                            OutputType.WIRED -> R.string.output_wired
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (type == OutputType.A2DP) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.hint_a2dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.message?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

package com.dps.droidpadmacos.system

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.dps.droidpadmacos.R
import com.dps.droidpadmacos.ui.theme.DroidPadMacOSTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class GuardSetupActivity : ComponentActivity() {
    override fun dump(prefix: String, fd: java.io.FileDescriptor?, writer: java.io.PrintWriter, args: Array<out String>?) {
        super.dump(prefix, fd, writer, args)
        writer.println("${prefix}LocalGuardSetup phase=${GuardSetupState.phase.value}")
        writer.println("${prefix}RootGuardSetup phase=${RootGestureGuard.phase.value}")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DroidPadMacOSTheme { SetupScreen() } }
    }

    private fun startSetup() {
        startForegroundService(Intent(this, PairingService::class.java).setAction(PairingService.ACTION_START))
        openSettings("android.settings.WIRELESS_DEBUGGING_SETTINGS", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    }

    private fun openSettings(vararg actions: String) {
        for (action in actions) try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) { }
        Toast.makeText(this, R.string.guard_settings_unavailable, Toast.LENGTH_LONG).show()
    }

    @Composable private fun SetupScreen() {
        val phase by GuardSetupState.phase.collectAsState()
        val rootPhase by RootGestureGuard.phase.collectAsState()
        val usesRoot = Build.VERSION.SDK_INT < 30
        var ready by remember { mutableStateOf(false) }
        val prefs = remember { getSharedPreferences("DroidPadSettings", MODE_PRIVATE) }
        var enabled by remember { mutableStateOf(prefs.getBoolean("guard_enabled", true)) }
        var manual by rememberSaveable { mutableStateOf(false) }
        var pairingPort by rememberSaveable { mutableStateOf("") }
        // Do not save the one-time pairing code in instance state.
        var code by remember { mutableStateOf("") }
        var connectPort by rememberSaveable { mutableStateOf("") }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startSetup()
            else Toast.makeText(this, R.string.guard_notification_needed, Toast.LENGTH_LONG).show()
        }
        LaunchedEffect(Unit) {
            while (true) {
                ready = withContext(Dispatchers.IO) {
                    GuardConnection.available(this@GuardSetupActivity, minimumProtocol = GestureGuardBridge.VERSION) ||
                        (usesRoot && RootGestureGuard.available(this@GuardSetupActivity))
                }
                delay(1500)
            }
        }
        val busy = phase == GuardSetupPhase.PAIRING || phase == GuardSetupPhase.STARTING
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.guard_setup_title), style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = { finish() }) { Text(stringResource(R.string.ui_done)) }
                }
                Text(stringResource(if (usesRoot) R.string.guard_root_intro else R.string.guard_intro))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.guard_enabled), modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = {
                        enabled = it
                        prefs.edit().putBoolean("guard_enabled", it).apply()
                        if (it && usesRoot) RootGestureGuard.ensureStarted(this@GuardSetupActivity, retry = true)
                    })
                }
                Card(Modifier.fillMaxWidth()) {
                    val message = when {
                        !enabled -> R.string.guard_disabled
                        ready -> R.string.guard_ready
                        !usesRoot -> phase.message()
                        rootPhase == RootGuardPhase.STARTING -> R.string.guard_root_starting
                        rootPhase == RootGuardPhase.FAILED -> R.string.guard_root_failed
                        else -> R.string.guard_idle
                    }
                    Text(stringResource(message),
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    Text(stringResource(R.string.guard_step_developer))
                    TextButton(onClick = { openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS) }) {
                        Text(stringResource(R.string.guard_about_phone))
                    }
                    Text(stringResource(R.string.guard_step_pair))
                    Button(enabled = !busy, onClick = {
                        when {
                            NotificationManagerCompat.from(this@GuardSetupActivity).areNotificationsEnabled() -> startSetup()
                            Build.VERSION.SDK_INT >= 33 -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else -> startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                        }
                    }) { Text(stringResource(if (ready) R.string.guard_setup_again else R.string.guard_start_setup)) }
                    Text(stringResource(R.string.guard_step_notification))
                    Text(stringResource(R.string.guard_restart_hint))
                    if (phase != GuardSetupPhase.IDLE && phase != GuardSetupPhase.READY) {
                        TextButton(onClick = {
                            startService(Intent(this@GuardSetupActivity, PairingService::class.java)
                                .setAction(PairingService.ACTION_STOP))
                        }) { Text(stringResource(R.string.guard_cancel)) }
                    }
                    TextButton(onClick = { manual = !manual }) { Text(stringResource(R.string.guard_manual)) }
                    if (manual) {
                        Text(stringResource(R.string.guard_manual_hint))
                        OutlinedTextField(pairingPort, { pairingPort = it.filter(Char::isDigit).take(5) },
                            label = { Text(stringResource(R.string.guard_pairing_port)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        OutlinedTextField(code, { code = it.filter { c -> c in '0'..'9' }.take(6) },
                            label = { Text(stringResource(R.string.guard_code)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
                        Button(enabled = !busy && code.length == 6 && pairingPort.toIntOrNull() in 1..65535, onClick = {
                            startForegroundService(Intent(this@GuardSetupActivity, PairingService::class.java)
                                .setAction(PairingService.ACTION_PAIR).putExtra(PairingService.PORT, pairingPort.toInt())
                                .putExtra(PairingService.CODE, code))
                            code = ""
                        }) { Text(stringResource(R.string.guard_pair)) }
                        OutlinedTextField(connectPort, { connectPort = it.filter(Char::isDigit).take(5) },
                            label = { Text(stringResource(R.string.guard_connect_port)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        Button(enabled = !busy && connectPort.toIntOrNull() in 1..65535, onClick = {
                            startForegroundService(Intent(this@GuardSetupActivity, PairingService::class.java)
                                .setAction(PairingService.ACTION_CONNECT).putExtra(PairingService.PORT, connectPort.toInt()))
                        }) { Text(stringResource(R.string.guard_activate)) }
                    }
                } else {
                    Text(stringResource(R.string.guard_older_android))
                    Button(enabled = enabled && rootPhase != RootGuardPhase.STARTING, onClick = {
                        RootGestureGuard.ensureStarted(this@GuardSetupActivity, retry = true)
                    }) { Text(stringResource(R.string.guard_root_retry)) }
                }
                TextButton(onClick = {
                    try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                        "https://github.com/listentodella/MacTrack/blob/main/docs/SYSTEM_GESTURES.md"))) }
                    catch (_: ActivityNotFoundException) { }
                }) { Text(stringResource(R.string.guard_help)) }
            }
        }
    }
}

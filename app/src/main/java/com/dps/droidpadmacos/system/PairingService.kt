package com.dps.droidpadmacos.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.dps.droidpadmacos.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Visible, user-initiated setup only. It stops after success, cancellation or five minutes. */
class PairingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var discovery: LocalAdbDiscovery? = null
    private var pairingPort = 0
    private var connectPort = 0
    private var busy = false
    private var paired = false
    private var closed = false
    private val attemptedPorts = mutableSetOf<Int>()
    private val timeout = Runnable { finish(GuardSetupPhase.FAILED) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { finish(GuardSetupPhase.IDLE); return START_NOT_STICKY }
        if (Build.VERSION.SDK_INT < 30) { stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.guard_setup_title), NotificationManager.IMPORTANCE_HIGH))
        startForeground(NOTIFICATION, notification())
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 5 * 60 * 1000L)
        if (intent?.action == ACTION_PAIR) {
            val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE)?.toString()
                ?: intent.getStringExtra(CODE).orEmpty()
            val port = intent.getIntExtra(PORT, pairingPort)
            if (!busy && port in 1..65535 && code.matches(Regex("[0-9]{6}"))) pair(port, code)
            else if (!busy) update(GuardSetupPhase.CODE)
        } else if (intent?.action == ACTION_CONNECT) {
            connectPort = intent.getIntExtra(PORT, connectPort)
            if (!busy && connectPort in 1..65535) activate(connectPort, reportFailure = true)
        } else if (!busy) {
            discovery?.close()
            attemptedPorts.clear()
            pairingPort = 0
            connectPort = 0
            update(GuardSetupPhase.SEARCHING)
            discovery = LocalAdbDiscovery(this) { isPairing, port ->
                handler.post {
                    if (closed) return@post
                    if (isPairing) {
                        pairingPort = port
                        if (!busy && !paired) update(if (port > 0) GuardSetupPhase.CODE else GuardSetupPhase.SEARCHING)
                    } else {
                        connectPort = port
                        if (port > 0 && !busy && attemptedPorts.add(port)) activate(port, reportFailure = paired)
                    }
                }
            }.also { it.start() }
        }
        return START_NOT_STICKY
    }

    private fun pair(port: Int, code: String) {
        busy = true
        update(GuardSetupPhase.PAIRING)
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                try { LocalAdb(this@PairingService).use { it.pairLocal(port, code) }; true }
                catch (failure: Exception) { android.util.Log.e("LocalGuardSetup", "Local pairing failed", failure); false }
            }
            busy = false
            paired = success
            if (success && connectPort > 0) activate(connectPort, reportFailure = true)
            else update(if (success) GuardSetupPhase.PAIRED else GuardSetupPhase.FAILED)
        }
    }

    private fun activate(port: Int, reportFailure: Boolean) {
        busy = true
        update(GuardSetupPhase.STARTING)
        scope.launch {
            var needsPairing = false
            val success = withContext(Dispatchers.IO) {
                try { LocalAdb(this@PairingService).use { it.startGuard(port) }; true }
                catch (failure: Exception) {
                    needsPairing = failure is io.github.muntashirakon.adb.AdbPairingRequiredException ||
                        failure is io.github.muntashirakon.adb.AdbAuthenticationFailedException
                    if (!needsPairing) android.util.Log.e("LocalGuardSetup", "Local activation failed", failure)
                    false
                }
            }
            busy = false
            if (success) {
                getSharedPreferences("DroidPadSettings", MODE_PRIVATE).edit().putBoolean("guard_setup_done", true).apply()
                finish(GuardSetupPhase.READY)
            } else update(if (reportFailure || !needsPairing) GuardSetupPhase.FAILED else if (pairingPort > 0) GuardSetupPhase.CODE else GuardSetupPhase.SEARCHING)
        }
    }

    private fun update(phase: GuardSetupPhase) {
        GuardSetupState.update(phase)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
    }

    private fun notification(): Notification {
        val phase = GuardSetupState.phase.value
        val open = PendingIntent.getActivity(this, 0, Intent(this, GuardSetupActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 1, Intent(this, PairingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.guard_setup_title))
            .setContentText(getString(phase.message()))
            .setStyle(Notification.BigTextStyle().bigText(getString(phase.message())))
            .setContentIntent(open).setOngoing(phase != GuardSetupPhase.READY).setAutoCancel(phase == GuardSetupPhase.READY)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        if (phase != GuardSetupPhase.READY) builder.addAction(
            Notification.Action.Builder(null, getString(R.string.guard_cancel), cancel).build())
        if (pairingPort > 0 && !busy) {
            val reply = PendingIntent.getService(this, 2, Intent(this, PairingService::class.java).setAction(ACTION_PAIR),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            builder.addAction(Notification.Action.Builder(null, getString(R.string.guard_enter_code), reply)
                .addRemoteInput(RemoteInput.Builder(CODE).setLabel(getString(R.string.guard_code)).build())
                .setAllowGeneratedReplies(false).build())
        }
        return builder.build()
    }

    private fun finish(phase: GuardSetupPhase) {
        GuardSetupState.update(phase)
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (phase == GuardSetupPhase.READY) getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION, notification())
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        closed = true
        discovery?.close()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.dps.droidpadmacos.GUARD_SETUP"
        const val ACTION_STOP = "com.dps.droidpadmacos.GUARD_SETUP_STOP"
        const val ACTION_PAIR = "com.dps.droidpadmacos.GUARD_PAIR"
        const val ACTION_CONNECT = "com.dps.droidpadmacos.GUARD_CONNECT"
        const val CODE = "pairing_code"
        const val PORT = "port"
        private const val CHANNEL = "local_guard_setup"
        private const val NOTIFICATION = 3082
    }
}

internal fun GuardSetupPhase.message(): Int = when (this) {
    GuardSetupPhase.IDLE -> R.string.guard_idle
    GuardSetupPhase.SEARCHING -> R.string.guard_searching
    GuardSetupPhase.CODE -> R.string.guard_code_found
    GuardSetupPhase.PAIRING -> R.string.guard_pairing
    GuardSetupPhase.PAIRED -> R.string.guard_paired
    GuardSetupPhase.STARTING -> R.string.guard_starting
    GuardSetupPhase.READY -> R.string.guard_ready
    GuardSetupPhase.FAILED -> R.string.guard_failed
}

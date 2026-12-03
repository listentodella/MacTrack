package com.dps.droidpadmacos.system

import android.content.Context
import android.os.Process
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Optional privileged helper; leases stop renewing if the main thread stops responding. */
class GestureGuardClient(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val prefs = context.getSharedPreferences("DroidPadSettings", Context.MODE_PRIVATE)
    private val directory = File(context.filesDir, "gesture-guard")
    private val protectedState = MutableStateFlow(false)
    val isProtected = protectedState.asStateFlow()
    private val darkState = MutableStateFlow(false)
    val isBacklightOff = darkState.asStateFlow()
    private val screenshotState = MutableStateFlow(false)
    val isScreenshotSuppressed = screenshotState.asStateFlow()
    private var darkRequested = false
    private var worker: Job? = null

    fun setEnabled(enabled: Boolean, backlightOff: Boolean = false) {
        darkRequested = backlightOff
        val requested = enabled && prefs.getBoolean("guard_enabled", true)
        if (requested == (worker != null)) return
        worker?.cancel()
        worker = null
        protectedState.value = false
        darkState.value = false
        screenshotState.value = false
        if (!requested) return
        RootGestureGuard.ensureStarted(app)
        worker = scope.launch {
            var connection: GuardConnection? = null
            val lease = File(directory, "lease-${UUID.randomUUID()}")
            val temporary = File(directory, "${lease.name}.tmp")
            val status = File(directory, "status")
            var nextActivationCheck = 0L
            try {
                while (isActive) {
                    // Capture on the UI thread, before doing file IO. An ANR cannot renew a lease.
                    val now = SystemClock.uptimeMillis()
                    val dark = darkRequested
                    protectedState.value = withContext(Dispatchers.IO) {
                        // Prefer the built-in, non-root helper. Retain compatibility with 1.1.3's helper.
                        try {
                            if (connection == null) connection = GuardConnection(app)
                            val enabled = connection!!.renew(now, dark)
                            darkState.value = connection!!.backlightOff
                            screenshotState.value = connection!!.screenshotSuppressed
                            return@withContext enabled
                        } catch (_: Exception) {
                            try { connection?.close() } catch (_: Exception) { }
                            connection = null
                            screenshotState.value = false
                        }
                        try {
                            directory.mkdirs()
                            if (status.createNewFile()) status.writeText("0 0\n")
                            val rootStatus = RootGestureGuard.status(app)
                            val guardedDark = dark && rootStatus?.touchPowerGuarded == true
                            temporary.writeText("${Process.myPid()} $now ${if (guardedDark) 1 else 0}\n")
                            if (!temporary.renameTo(lease)) throw IOException("Lease rename failed")
                            darkState.value = guardedDark && rootStatus?.backlightOff == true
                            if (rootStatus == null && now >= nextActivationCheck) {
                                nextActivationCheck = now + 5000
                                RootGestureGuard.ensureStarted(app)
                            }
                            rootStatus?.protected == true
                        } catch (_: IOException) {
                            darkState.value = false
                            false
                        }
                    }
                    delay(250)
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    try { connection?.close() } catch (_: Exception) { }
                    lease.delete()
                    temporary.delete()
                }
            }
        }
    }
}

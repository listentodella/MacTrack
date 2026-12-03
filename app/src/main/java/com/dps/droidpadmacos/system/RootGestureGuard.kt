package com.dps.droidpadmacos.system

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.core.content.edit
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

enum class RootGuardPhase { IDLE, STARTING, READY, FAILED }

/** Activation outlives an Activity's focus loss to the normal root authorization dialog.
 * It never creates leases: only a responsive, foreground touchpad can request protection.
 */
object RootGestureGuard {
    private const val RETRY_REQUIRED = "guard_root_retry_required"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activation = Mutex()
    private val mutablePhase = MutableStateFlow(RootGuardPhase.IDLE)
    val phase = mutablePhase.asStateFlow()

    internal fun status(context: Context): RootGuardStatus? = try {
        val file = File(context.filesDir, "gesture-guard/status")
        if (file.length() in 1..128) RootGuardStatus.parse(file.readText(), SystemClock.uptimeMillis()) else null
    } catch (_: Exception) { null }

    fun available(context: Context): Boolean = status(context) != null

    fun ensureStarted(context: Context, retry: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 30) return
        val app = context.applicationContext
        scope.launch {
            if (!activation.tryLock()) return@launch
            try {
                val prefs = app.getSharedPreferences("DroidPadSettings", Context.MODE_PRIVATE)
                if (!prefs.getBoolean("guard_enabled", true)) return@launch
                // A saved status from before a reboot must not count as a live service.
                if (GuardConnection.available(app) || responsive(app)) {
                    prefs.edit(commit = true) { putBoolean(RETRY_REQUIRED, false) }
                    mutablePhase.value = RootGuardPhase.READY
                    return@launch
                }
                if (!retry && prefs.getBoolean(RETRY_REQUIRED, false)) {
                    mutablePhase.value = RootGuardPhase.FAILED
                    return@launch
                }
                mutablePhase.value = RootGuardPhase.STARTING
                // Persist before su: even an interrupted authorization must not prompt in a loop.
                if (!prefs.edit().putBoolean(RETRY_REQUIRED, true).commit()) {
                    mutablePhase.value = RootGuardPhase.FAILED
                    return@launch
                }
                val ready = activate(app)
                if (ready) prefs.edit(commit = true) { putBoolean(RETRY_REQUIRED, false) }
                mutablePhase.value = if (ready) RootGuardPhase.READY else RootGuardPhase.FAILED
            } finally {
                activation.unlock()
            }
        }
    }

    private suspend fun responsive(context: Context): Boolean {
        val before = status(context) ?: return false
        delay(200)
        val after = status(context) ?: return false
        return after.timestamp > before.timestamp
    }

    private suspend fun activate(context: Context): Boolean {
        var process: java.lang.Process? = null
        return try {
            val directory = File(context.filesDir, "gesture-guard").apply { mkdirs() }
            File(directory, "status").apply { if (createNewFile()) writeText("0 0\n") }
            File(directory, "singleton").createNewFile()
            // Arguments come only from Android, but quote the APK path for the su shell.
            val apk = "'" + context.applicationInfo.sourceDir.replace("'", "'\\''") + "'"
            val command = "CLASSPATH=$apk nohup app_process /system/bin " +
                "--nice-name=DroidPadGestureGuard " +
                "com.dps.droidpadmacos.system.GestureGuardServer ${Process.myUid()} </dev/null 2>&1 &"
            // Open output as the app, before su; the root shell never follows a log path.
            process = ProcessBuilder("su", "-c", command).redirectErrorStream(true)
                .redirectOutput(File(directory, "root-start.log")).start()
            process.outputStream.close()
            if (!process.waitFor(45, TimeUnit.SECONDS) || process.exitValue() != 0) return false
            repeat(20) {
                if (responsive(context)) return true
                delay(150)
            }
            false
        } catch (_: Exception) {
            false // Missing su, denied root and restricted firmware retain ordinary touch controls.
        } finally {
            process?.let {
                if (it.isAlive) it.destroy()
                it.inputStream.close()
                it.errorStream.close()
            }
        }
    }
}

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
    private val directory = File(context.filesDir, "gesture-guard")
    private val protectedState = MutableStateFlow(false)
    val isProtected = protectedState.asStateFlow()
    private var worker: Job? = null

    fun setEnabled(enabled: Boolean) {
        if (enabled == (worker != null)) return
        worker?.cancel()
        worker = null
        protectedState.value = false
        if (!enabled) return
        worker = scope.launch {
            val lease = File(directory, "lease-${UUID.randomUUID()}")
            val temporary = File(directory, "${lease.name}.tmp")
            val status = File(directory, "status")
            try {
                while (isActive) {
                    // Capture on the UI thread, before doing file IO. An ANR cannot renew a lease.
                    val now = SystemClock.uptimeMillis()
                    protectedState.value = withContext(Dispatchers.IO) {
                        try {
                            directory.mkdirs()
                            if (status.createNewFile()) status.writeText("0 0\n")
                            temporary.writeText("${Process.myPid()} $now\n")
                            if (!temporary.renameTo(lease)) throw IOException("Lease rename failed")
                            val reply = status.readText().trim().split(' ')
                            val age = now - (reply.getOrNull(0)?.toLongOrNull() ?: 0L)
                            reply.getOrNull(1) == "1" && age in -250L..700L
                        } catch (_: IOException) {
                            false
                        }
                    }
                    delay(250)
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    lease.delete()
                    temporary.delete()
                }
            }
        }
    }
}

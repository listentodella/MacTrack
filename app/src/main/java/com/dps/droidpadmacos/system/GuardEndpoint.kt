package com.dps.droidpadmacos.system

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.SecureRandom

internal data class GuardEndpoint(val port: Int, val secret: ByteArray) {
    companion object {
        private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "guard-endpoint"))
        fun load(context: Context): GuardEndpoint {
            val fields = file(context).readFully().toString(Charsets.US_ASCII).trim().split(' ')
            require(fields.size == 2 && fields[0].toInt() in 1..65535 && fields[1].matches(Regex("[0-9a-f]{64}")))
            return GuardEndpoint(fields[0].toInt(), fields[1].chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        }
        fun create(context: Context): GuardEndpoint {
            val endpoint = GuardEndpoint(ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort },
                ByteArray(32).also { SecureRandom().nextBytes(it) })
            val file = file(context)
            val output = file.startWrite()
            try {
                output.write((endpoint.port.toString() + " " + endpoint.secret.joinToString("") { "%02x".format(it) }).toByteArray())
                file.finishWrite(output)
            } catch (failure: Exception) { file.failWrite(output); throw failure }
            return endpoint
        }
    }
}

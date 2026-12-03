package com.dps.droidpadmacos.system

import android.content.Context
import java.net.Socket
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.MessageDigest
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** Private local IPC. Neither commands nor leases travel over Wi-Fi. */
class GuardConnection(context: Context) : Closeable {
    private val socket = Socket()
    private val input: DataInputStream
    private val output: DataOutputStream
    val serverUid: Int
    val protocol: Int
    var backlightOff: Boolean = false
        private set
    var screenshotSuppressed: Boolean = false
        private set

    init {
        try {
            val endpoint = GuardEndpoint.load(context)
            socket.connect(InetSocketAddress("127.0.0.1", endpoint.port), 800)
            socket.soTimeout = 800
            socket.tcpNoDelay = true
            input = DataInputStream(socket.inputStream)
            output = DataOutputStream(socket.outputStream)
            val serverNonce = ByteArray(32).also { input.readFully(it) }
            val clientNonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
            output.write(clientNonce)
            output.write(GuardAuthentication.proof(endpoint.secret, "client", serverNonce, clientNonce))
            output.flush()
            val reply = ByteArray(32).also { input.readFully(it) }
            if (!MessageDigest.isEqual(reply, GuardAuthentication.proof(endpoint.secret, "server", serverNonce, clientNonce)))
                throw IOException("Helper authentication failed")
            protocol = input.readInt()
            if (protocol !in 2..5) throw IOException("Unsupported helper protocol")
            serverUid = input.readInt()
            if (serverUid != 2000 && serverUid != 0) throw IOException("Unexpected helper identity")
        } catch (failure: Exception) {
            socket.close()
            throw failure
        }
    }

    fun renew(timestamp: Long, dark: Boolean = false): Boolean {
        output.writeByte(if (protocol >= 3) 3 else 1)
        output.writeLong(timestamp)
        // v3 only controls the backlight; v4 also guards observable touch power.
        if (protocol >= 3) output.writeBoolean(dark && protocol >= 4)
        output.flush()
        val protected = input.readBoolean()
        val reportedDark = protocol >= 3 && input.readBoolean()
        screenshotSuppressed = protocol >= 5 && input.readBoolean()
        backlightOff = reportedDark && dark && protocol >= 4
        return protected
    }

    override fun close() { socket.close() }

    companion object {
        fun available(context: Context, minimumProtocol: Int = 2): Boolean =
            try { GuardConnection(context).use { it.protocol >= minimumProtocol } } catch (_: Exception) { false }
    }
}

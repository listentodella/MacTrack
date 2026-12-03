package com.dps.droidpadmacos.system

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.AtomicFile
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.LocalPairing
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

/** Only loopback is exposed to callers; the UI cannot execute arbitrary commands. */
class LocalAdb(context: Context) : AbsAdbConnectionManager() {
    private val app = context.applicationContext
    private val identity = loadIdentity(app)

    init {
        setApi(Build.VERSION.SDK_INT)
        setHostAddress("127.0.0.1")
        setTimeout(8, TimeUnit.SECONDS)
        setThrowOnUnauthorised(true)
    }

    override fun getPrivateKey(): PrivateKey = identity.first
    override fun getCertificate(): Certificate = identity.second
    override fun getDeviceName(): String = "DroidPad"

    fun pairLocal(port: Int, code: String) {
        require(port in 1..65535 && code.matches(Regex("[0-9]{6}")))
        LocalPairing.pair(port, code, privateKey, certificate)
    }

    // LibADB caches its SSLContext. Do not destroy the key captured by that context.
    override fun close() { disconnect() }

    fun startGuard(port: Int) {
        require(port in 1..65535)
        if (GuardConnection.available(app, minimumProtocol = GestureGuardBridge.VERSION)) return
        if (!connect("127.0.0.1", port)) throw IOException("Local connection unavailable")
        val apk = app.applicationInfo.sourceDir
        // sourceDir comes from PackageManager, never user input. Still quote it as shell code.
        val quoted = "'" + apk.replace("'", "'\\''") + "'"
        val endpoint = GuardEndpoint.create(app)
        // Pass the secret through stdin, never command-line arguments, files or logs on the shell side.
        val command = "read -r guard_secret; (printf '%s\\n' \"\$guard_secret\" | CLASSPATH=$quoted nohup app_process /system/bin " +
            "--nice-name=DroidPadLocalGuard com.dps.droidpadmacos.system.GestureGuardBridge " +
            "${Process.myUid()} ${endpoint.port}) >/dev/null 2>&1 &"
        var failure: Exception? = null
        openStream("shell:$command").use { stream ->
            stream.openOutputStream().apply {
                write((endpoint.secret.joinToString("") { "%02x".format(it) } + "\n").toByteArray())
                flush()
            }
            val deadline = SystemClock.elapsedRealtime() + 8000
            while (SystemClock.elapsedRealtime() < deadline) {
                try { GuardConnection(app).use { return } } catch (error: Exception) { failure = error }
                Thread.sleep(100)
            }
        }
        throw IOException("System protection unavailable", failure)
    }

    companion object {
        @Synchronized private fun loadIdentity(context: Context): Pair<PrivateKey, Certificate> {
            // Deliberately excluded from both cloud backup and device transfer.
            val file = AtomicFile(File(context.noBackupFilesDir, "local-adb-identity"))
            if (file.baseFile.exists()) {
                DataInputStream(ByteArrayInputStream(file.readFully())).use { input ->
                    fun readPart(): ByteArray {
                        val count = input.readInt()
                        require(count in 1..16384)
                        return ByteArray(count).also { input.readFully(it) }
                    }
                    val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(readPart()))
                    val certificate = CertificateFactory.getInstance("X.509")
                        .generateCertificate(ByteArrayInputStream(readPart()))
                    return key to certificate
                }
            }
            val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val subject = X500Name("CN=DroidPad local debugging")
            val now = System.currentTimeMillis()
            val certificate = JcaX509CertificateConverter().getCertificate(
                JcaX509v3CertificateBuilder(subject, BigInteger(128, SecureRandom()),
                    Date(now - 86400000L), Date(now + 10L * 365 * 86400000L), subject, keyPair.public)
                    .build(JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)))
            val bytes = ByteArrayOutputStream().also { buffer ->
                DataOutputStream(buffer).use { output ->
                    listOf(keyPair.private.encoded, certificate.encoded).forEach {
                        output.writeInt(it.size)
                        output.write(it)
                    }
                }
            }.toByteArray()
            val output = file.startWrite()
            try { output.write(bytes); file.finishWrite(output) }
            catch (failure: Exception) { file.failWrite(output); throw failure }
            return keyPair.private to certificate
        }
    }
}

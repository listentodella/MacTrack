package com.dps.droidpadmacos.bluetooth

/** ATT/HOGP wire rules, independent of Android for host unit tests. */
internal object BleHidProtocol {
    // Primary advertising: flags 3 + HID UUID 4 + name header 2, leaving 22 bytes.
    fun deviceName(model: String): String {
        val suffix = model.replace(Regex("[^A-Za-z0-9-]"), "-").trim('-').ifEmpty { "Android8" }
        return "DroidPad-" + suffix.take(13)
    }
    val inputSizes = mapOf(1 to 4, 2 to 8, 3 to 1, 4 to 1)
    fun readValueAtOffset(value: ByteArray, offset: Int): ByteArray? {
        if (offset !in 0..value.size) return null
        return value.copyOfRange(offset, value.size)
    }
    fun notificationsEnabled(value: ByteArray): Boolean? = when {
        value.contentEquals(byteArrayOf(1, 0)) -> true
        value.contentEquals(byteArrayOf(0, 0)) -> false
        else -> null
    }
    fun bootReport(id: Int, value: ByteArray): ByteArray? = when {
        id == 1 && value.size == 4 -> value.copyOf(3)
        id == 2 && value.size == 8 -> value.copyOf()
        else -> null
    }
}

internal class BleHidSubscriptions {
    var enabled: Set<String> = emptySet()
        private set
    private var encryptedLink = false
    private val mouseSubscribed: Boolean get() = report(1) in enabled || boot(1) in enabled
    val mouseReady: Boolean get() = encryptedLink && mouseSubscribed

    fun awaitingCachedLeMouse(bonded: Boolean, leOnly: Boolean): Boolean =
        bonded && leOnly && mouseSubscribed && !encryptedLink

    fun beginLink(saved: Set<String> = emptySet()) {
        enabled = saved.toSet()
        encryptedLink = false
    }

    fun setEnabled(key: String, subscribe: Boolean) {
        enabled = if (subscribe) enabled + key else enabled - key
        confirmEncryption()
    }

    fun confirmEncryption() { encryptedLink = true }

    companion object {
        fun report(id: Int) = "report-$id"
        fun boot(id: Int) = "boot-$id"
    }
}

package com.dps.droidpadmacos.system

/** A heartbeat reports availability even while protection is released. */
internal data class RootGuardStatus(
    val timestamp: Long,
    val protected: Boolean,
    val backlightOff: Boolean = false,
    val touchPowerGuarded: Boolean = false,
) {
    companion object {
        fun parse(text: String, now: Long): RootGuardStatus? {
            if (text.length > 128) return null
            val fields = text.trim().split(Regex("\\s+"))
            if (fields.size !in 2..4) return null
            val timestamp = fields[0].toLongOrNull() ?: return null
            if (timestamp <= 0 || now < 0 || timestamp > now + 250 || timestamp < now - 700) return null
            val protected = when (fields[1]) { "0" -> false; "1" -> true; else -> return null }
            val backlightOff = when (fields.getOrNull(2)) { null, "0" -> false; "1" -> true; else -> return null }
            val touchPowerGuarded = when (fields.getOrNull(3)) { null -> false; "4" -> true; else -> return null }
            return RootGuardStatus(timestamp, protected, backlightOff, touchPowerGuarded)
        }
    }
}

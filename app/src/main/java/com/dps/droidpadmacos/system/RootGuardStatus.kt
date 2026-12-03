package com.dps.droidpadmacos.system

/** A heartbeat reports availability even while protection is released. */
internal data class RootGuardStatus(val timestamp: Long, val protected: Boolean) {
    companion object {
        fun parse(text: String, now: Long): RootGuardStatus? {
            if (text.length > 128) return null
            val fields = text.trim().split(Regex("\\s+"))
            if (fields.size != 2) return null
            val timestamp = fields[0].toLongOrNull() ?: return null
            if (timestamp <= 0 || now < 0 || timestamp > now + 250 || timestamp < now - 700) return null
            val protected = when (fields[1]) { "0" -> false; "1" -> true; else -> return null }
            return RootGuardStatus(timestamp, protected)
        }
    }
}

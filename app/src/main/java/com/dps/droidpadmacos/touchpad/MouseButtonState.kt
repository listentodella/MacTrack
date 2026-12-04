package com.dps.droidpadmacos.touchpad

/** Keeps a delayed click release from releasing a newer click or held drag. */
class MouseButtonState(private val transmit: (Byte) -> Unit) {
    private var buttons: Byte = 0
    private var nextClick = 0L
    private var pendingClick: Long? = null

    @Synchronized
    fun current(): Byte = buttons

    @Synchronized
    fun press(button: Byte) {
        if (pendingClick != null) {
            pendingClick = null
            emit(0)
        }
        emit((buttons.toInt() or button.toInt()).toByte())
    }

    @Synchronized
    fun beginClick(button: Byte): Long? {
        // A queued tap must not interrupt a button that is being held.
        if (pendingClick == null && buttons != 0.toByte()) return null
        if (pendingClick != null) emit(0)
        val token = ++nextClick
        pendingClick = token
        emit(button)
        return token
    }

    @Synchronized
    fun finishClick(token: Long) {
        if (pendingClick != token) return
        release()
    }

    @Synchronized
    fun release() {
        pendingClick = null
        emit(0)
    }

    private fun emit(value: Byte) {
        buttons = value
        transmit(value)
    }
}

package com.dps.droidpadmacos.bluetooth

import android.bluetooth.BluetoothDevice

/** Transport boundary: do not load API 28 HID callback classes on Android 8. */
internal interface HidTransport {
    interface Events {
        fun onReady()
        fun onUnavailable()
        fun onAppStatusChanged(registered: Boolean)
        fun onConnectionStateChanged(device: BluetoothDevice?, state: Int)
        fun onVirtualCableUnplug()
        fun onError(message: String)
    }
    fun start(): Boolean
    fun registerApp(): Boolean
    fun unregisterApp(): Boolean
    fun connect(device: BluetoothDevice): Boolean
    fun disconnect(device: BluetoothDevice): Boolean
    fun sendReport(device: BluetoothDevice, id: Int, data: ByteArray): Boolean
    fun diagnostics(): String = javaClass.simpleName
    fun close()
}

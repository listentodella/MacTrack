package com.dps.droidpadmacos.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import androidx.annotation.RequiresApi

/** Existing classic HID transport, isolated from the API 26/27 class loader. */
@RequiresApi(28)
@SuppressLint("MissingPermission")
internal class ClassicHidTransport(
    private val context: Context,
    private val events: HidTransport.Events
) : HidTransport {
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private var device: BluetoothHidDevice? = null
    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) =
            events.onAppStatusChanged(registered)
        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) =
            events.onConnectionStateChanged(device, state)
        override fun onVirtualCableUnplug(device: BluetoothDevice?) = events.onVirtualCableUnplug()
    }
    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                device = proxy as BluetoothHidDevice
                events.onReady()
            }
        }
        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                device = null
                events.onUnavailable()
            }
        }
    }
    override fun start(): Boolean = adapter?.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE) == true
    override fun registerApp(): Boolean = device?.registerApp(
        HidConstants.getSdpSettings(), null, HidConstants.getQosSettings(), { it.run() }, callback
    ) == true
    override fun unregisterApp(): Boolean = device?.unregisterApp() == true
    override fun connect(device: BluetoothDevice): Boolean = this.device?.connect(device) == true
    override fun disconnect(device: BluetoothDevice): Boolean = this.device?.disconnect(device) == true
    override fun sendReport(device: BluetoothDevice, id: Int, data: ByteArray): Boolean =
        this.device?.sendReport(device, id, data) == true
    override fun close() {
        device?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        device = null
    }
}

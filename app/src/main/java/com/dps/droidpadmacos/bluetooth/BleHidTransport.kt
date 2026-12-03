package com.dps.droidpadmacos.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import com.dps.droidpadmacos.R
import java.util.ArrayDeque
import java.util.UUID

/** Standard HID over GATT for Android 8. */
@Suppress("DEPRECATION") // This backend deliberately targets Android 8 framework methods.
@SuppressLint("MissingPermission")
internal class BleHidTransport(
    private val context: Context,
    private val events: HidTransport.Events
) : HidTransport {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val handler = Handler(Looper.getMainLooper())
    private var server: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertisingSet: AdvertisingSet? = null
    private var advertisingCallback: AdvertisingSetCallback? = null
    private var pendingEnable: Boolean? = null
    @Volatile private var registered = false
    @Volatile private var advertising = false
    @Volatile private var registering = false
    @Volatile private var peer: BluetoothDevice? = null
    @Volatile private var inputReady = false
    @Volatile private var protocol = 1
    @Volatile private var suspended = false
    private val reports = mutableMapOf<Int, BluetoothGattCharacteristic>()
    private val bootReports = mutableMapOf<Int, BluetoothGattCharacteristic>()
    private val subscriptionKeys = mutableMapOf<BluetoothGattCharacteristic, String>()
    private val subscriptions = BleHidSubscriptions()
    private val savedSubscriptions = context.getSharedPreferences("ble_hid_subscriptions", Context.MODE_PRIVATE)
    private var observingBonds = false
    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
            val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
            when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                BluetoothDevice.BOND_NONE -> {
                    savedSubscriptions.edit().remove(device.address).apply()
                    if (peer == device) {
                        synchronized(lock) { subscriptions.beginLink() }
                        updateInputReady(device)
                    }
                }
                BluetoothDevice.BOND_BONDED -> synchronized(lock) {
                    if (peer == device) saveSubscriptions(device)
                }
            }
        }
    }
    private val pendingServices = ArrayDeque<BluetoothGattService>()
    private data class Notification(val device: BluetoothDevice, val characteristic: BluetoothGattCharacteristic, val bytes: ByteArray)
    private val lock = Any()
    private val notifications = ArrayDeque<Notification>()
    private var inFlight: Notification? = null
    private var closing = false
    @Volatile private var servicesReady = false
    @Volatile private var advertisingResult = "not requested"
    private var encryptionChecksLeft = 0
    private val checkCachedLink = object : Runnable {
        override fun run() {
            val device = peer ?: return
            if (closing || inputReady) return
            val bonded = device.bondState == BluetoothDevice.BOND_BONDED
            val leOnly = device.type == BluetoothDevice.DEVICE_TYPE_LE
            if (!synchronized(lock) { subscriptions.awaitingCachedLeMouse(bonded, leOnly) }) return
            when (oreoLinkEncrypted(device)) {
                true -> {
                    synchronized(lock) { subscriptions.confirmEncryption() }
                    updateInputReady(device)
                }
                false -> {
                    encryptionChecksLeft--
                    if (encryptionChecksLeft > 0) handler.postDelayed(this, 500L)
                }
                null -> return
            }
        }
    }

    private fun oreoLinkEncrypted(device: BluetoothDevice): Boolean? = try {
        BluetoothDevice::class.java.getMethod("isEncrypted").invoke(device) as? Boolean
    } catch (_: ReflectiveOperationException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private inner class AdvertisingCallbacks : AdvertisingSetCallback() {
        override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
            if (advertisingCallback !== this) return
            registering = false
            if (status != ADVERTISE_SUCCESS || set == null) {
                advertisingFailed(status)
                return
            }
            advertisingSet = set
            advertisingResult = "started"
            advertising = true
            events.onAppStatusChanged(true)
            peer?.let(::updateInputReady)
            syncAdvertising()
        }

        override fun onAdvertisingEnabled(set: AdvertisingSet, enable: Boolean, status: Int) {
            if (advertisingCallback !== this || set !== advertisingSet) return
            pendingEnable = null
            if (status != ADVERTISE_SUCCESS) {
                advertisingFailed(status)
                return
            }
            advertising = enable
            syncAdvertising()
        }
    }

    private fun syncAdvertising() {
        val set = advertisingSet ?: return
        val enable = peer == null
        if (pendingEnable != null || advertising == enable) return
        pendingEnable = enable
        set.enableAdvertising(enable, 0, 0)
    }

    private fun advertisingFailed(status: Int) {
        advertisingResult = "failed:$status"
        unregisterApp()
        events.onError(context.getString(R.string.ui_ble_advertise_failed, status))
    }

    private val callback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            handler.post {
                if (closing) return@post
                if (status != BluetoothGatt.GATT_SUCCESS || !addNextService()) {
                    close()
                    events.onError(context.getString(R.string.ui_ble_gatt_failed))
                }
            }
        }
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            handler.post {
                if (closing) return@post
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    if (peer != null && peer != device) { server?.cancelConnection(device); return@post }
                    if (peer == device) return@post
                    synchronized(lock) {
                        val saved = if (device.bondState == BluetoothDevice.BOND_BONDED) {
                            savedSubscriptions.getStringSet(device.address, emptySet()).orEmpty()
                        } else {
                            savedSubscriptions.edit().remove(device.address).apply()
                            emptySet()
                        }
                        subscriptions.beginLink(saved)
                        peer = device
                    }
                    protocol = 1
                    suspended = false
                    syncAdvertising()
                    encryptionChecksLeft = 40
                    handler.post(checkCachedLink)
                } else if (peer == device) {
                    resetConnection()
                    events.onConnectionStateChanged(device, BluetoothProfile.STATE_DISCONNECTED)
                    syncAdvertising()
                }
            }
        }
        override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            val value = when (characteristic.uuid) {
                uuid(0x2a19) -> {
                    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                    if (level < 0 || scale <= 0) {
                        server?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                        return
                    }
                    byteArrayOf((100 * level / scale).coerceIn(0, 100).toByte())
                }
                uuid(0x2a4e) -> byteArrayOf(protocol.toByte())
                else -> characteristic.value ?: byteArrayOf()
            }
            respondRead(device, requestId, offset, value)
            if ((characteristic.permissions and BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED) != 0) {
                onEncryptedAccess(device)
            }
        }
        override fun onDescriptorReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, descriptor: BluetoothGattDescriptor) {
            val value = if (descriptor.uuid == CCCD) synchronized(lock) {
                if (peer == device && subscriptionKeys[descriptor.characteristic] in subscriptions.enabled) byteArrayOf(1, 0) else byteArrayOf(0, 0)
            } else descriptor.value ?: byteArrayOf()
            respondRead(device, requestId, offset, value)
            if (descriptor.uuid == CCCD) onEncryptedAccess(device)
        }
        override fun onDescriptorWriteRequest(device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            val enabled = BleHidProtocol.notificationsEnabled(value)
            val key = subscriptionKeys[descriptor.characteristic]
            val status = when {
                preparedWrite -> BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED
                offset != 0 -> BluetoothGatt.GATT_INVALID_OFFSET
                descriptor.uuid != CCCD || key == null -> BluetoothGatt.GATT_WRITE_NOT_PERMITTED
                enabled == null -> BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED
                peer != device -> BluetoothGatt.GATT_FAILURE
                else -> BluetoothGatt.GATT_SUCCESS
            }
            if (status == BluetoothGatt.GATT_SUCCESS && key != null && enabled != null) synchronized(lock) {
                if (peer == device) {
                    subscriptions.setEnabled(key, enabled)
                    saveSubscriptions(device)
                }
            }
            if (responseNeeded) server?.sendResponse(device, requestId, status, offset, null)
            if (status == BluetoothGatt.GATT_SUCCESS) handler.post { updateInputReady(device) }
        }
        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            val status = when {
                preparedWrite -> BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED
                offset != 0 -> BluetoothGatt.GATT_INVALID_OFFSET
                peer != device -> BluetoothGatt.GATT_FAILURE
                value.size != 1 || value[0].toInt() !in 0..1 -> BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH
                characteristic.uuid == uuid(0x2a4e) -> { protocol = value[0].toInt(); BluetoothGatt.GATT_SUCCESS }
                characteristic.uuid == uuid(0x2a4c) -> { suspended = value[0] == 0.toByte(); BluetoothGatt.GATT_SUCCESS }
                else -> BluetoothGatt.GATT_WRITE_NOT_PERMITTED
            }
            if (responseNeeded) server?.sendResponse(device, requestId, status, offset, null)
            if (status == BluetoothGatt.GATT_SUCCESS) onEncryptedAccess(device)
        }
        override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
            server?.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null)
        }
        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            synchronized(lock) {
                if (inFlight?.device != device) return
                inFlight = null
            }
            if (status == BluetoothGatt.GATT_SUCCESS) handler.post { drain() }
            else handler.post { disconnect(device) }
        }
    }

    private fun saveSubscriptions(device: BluetoothDevice) {
        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            savedSubscriptions.edit().putStringSet(device.address, subscriptions.enabled.toSet()).apply()
        }
    }

    private fun onEncryptedAccess(device: BluetoothDevice) {
        handler.post {
            if (peer != device) return@post
            synchronized(lock) { subscriptions.confirmEncryption() }
            updateInputReady(device)
        }
    }

    private fun updateInputReady(device: BluetoothDevice) {
        if (peer != device) return
        val ready = servicesReady && advertisingSet != null && synchronized(lock) { subscriptions.mouseReady }
        if (ready == inputReady) return
        inputReady = ready
        if (!ready) synchronized(lock) { notifications.clear(); inFlight = null }
        events.onConnectionStateChanged(device, if (ready) BluetoothProfile.STATE_CONNECTED else BluetoothProfile.STATE_DISCONNECTED)
    }

    override fun start(): Boolean {
        if (adapter?.isMultipleAdvertisementSupported != true) {
            events.onError(context.getString(R.string.ui_ble_unsupported))
            return false
        }
        advertiser = adapter.bluetoothLeAdvertiser
        server = manager.openGattServer(context, callback)
        if (advertiser == null || server == null) {
            close()
            events.onError(context.getString(R.string.ui_ble_gatt_failed))
            return false
        }
        closing = false
        val bonded = adapter.bondedDevices.map { it.address }.toSet()
        val edit = savedSubscriptions.edit()
        (savedSubscriptions.all.keys - bonded).forEach { edit.remove(it) }
        edit.apply()
        context.registerReceiver(bondReceiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED))
        observingBonds = true
        pendingServices.add(hidService())
        val battery = BluetoothGattService(uuid(0x180f), BluetoothGattService.SERVICE_TYPE_PRIMARY)
        battery.addCharacteristic(readable(0x2a19, byteArrayOf(0), BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED))
        pendingServices.add(battery)
        val information = BluetoothGattService(uuid(0x180a), BluetoothGattService.SERVICE_TYPE_PRIMARY)
        information.addCharacteristic(readable(0x2a29, "DroidPad".toByteArray(Charsets.UTF_8)))
        pendingServices.add(information)
        return addNextService()
    }

    private fun addNextService(): Boolean {
        if (pendingServices.isEmpty()) {
            servicesReady = true
            events.onReady()
            peer?.let(::updateInputReady)
            return true
        }
        return server?.addService(pendingServices.removeFirst()) == true
    }

    private fun hidService(): BluetoothGattService {
        val service = BluetoothGattService(uuid(0x1812), BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(readable(0x2a4a, byteArrayOf(0x11, 0x01, 0, 0x02)))
        service.addCharacteristic(readable(0x2a4b, HidConstants.COMBINED_DESCRIPTOR))
        val protocolMode = BluetoothGattCharacteristic(uuid(0x2a4e), BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE, BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED or BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED)
        protocolMode.value = byteArrayOf(1)
        service.addCharacteristic(protocolMode)
        service.addCharacteristic(BluetoothGattCharacteristic(uuid(0x2a4c), BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE, BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED))
        for ((id, size) in BleHidProtocol.inputSizes) {
            val characteristic = inputCharacteristic(0x2a4d, size)
            val reference = BluetoothGattDescriptor(uuid(0x2908), BluetoothGattDescriptor.PERMISSION_READ)
            reference.value = byteArrayOf(id.toByte(), 1)
            characteristic.addDescriptor(reference)
            reports[id] = characteristic
            subscriptionKeys[characteristic] = BleHidSubscriptions.report(id)
            service.addCharacteristic(characteristic)
        }
        for ((id, spec) in mapOf(1 to (0x2a33 to 3), 2 to (0x2a22 to 8))) {
            val characteristic = inputCharacteristic(spec.first, spec.second)
            bootReports[id] = characteristic
            subscriptionKeys[characteristic] = BleHidSubscriptions.boot(id)
            service.addCharacteristic(characteristic)
        }
        return service
    }

    private fun readable(id: Int, value: ByteArray, permission: Int = BluetoothGattCharacteristic.PERMISSION_READ): BluetoothGattCharacteristic =
        BluetoothGattCharacteristic(uuid(id), BluetoothGattCharacteristic.PROPERTY_READ, permission).apply { this.value = value }

    private fun inputCharacteristic(id: Int, size: Int): BluetoothGattCharacteristic =
        BluetoothGattCharacteristic(uuid(id), BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY, BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED).apply {
            value = ByteArray(size)
            addDescriptor(BluetoothGattDescriptor(CCCD, BluetoothGattDescriptor.PERMISSION_READ_ENCRYPTED or BluetoothGattDescriptor.PERMISSION_WRITE_ENCRYPTED))
        }

    private fun respondRead(device: BluetoothDevice, requestId: Int, offset: Int, value: ByteArray) {
        val slice = BleHidProtocol.readValueAtOffset(value, offset)
        server?.sendResponse(device, requestId, if (slice == null) BluetoothGatt.GATT_INVALID_OFFSET else BluetoothGatt.GATT_SUCCESS, offset, slice)
    }

    override fun registerApp(): Boolean {
        if (closing || server == null) return false
        registered = true
        return advertisingCallback != null || startAdvertising()
    }

    private fun startAdvertising(): Boolean {
        val advertiser = advertiser ?: return false
        if (!registered || closing) return false
        registering = true
        advertisingResult = "requested"
        val callbacks = AdvertisingCallbacks()
        advertisingCallback = callbacks
        return try {
            advertiser.startAdvertisingSet(
                AdvertisingSetParameters.Builder()
                    .setLegacyMode(true)
                    .setConnectable(true)
                    .setScannable(true)
                    .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                    .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_MEDIUM)
                    .build(),
                AdvertiseData.Builder().addServiceUuid(ParcelUuid(uuid(0x1812))).setIncludeDeviceName(true).build(),
                null, null, null, callbacks
            )
            true
        } catch (error: RuntimeException) {
            advertisingResult = "exception:${error.javaClass.simpleName}:${error.message}"
            advertisingCallback = null
            registering = false
            registered = false
            events.onError(context.getString(R.string.ui_ble_advertise_failed, -1))
            false
        }
    }

    override fun unregisterApp(): Boolean {
        registered = false
        registering = false
        val callbacks = advertisingCallback
        advertisingCallback = null
        advertisingSet = null
        pendingEnable = null
        if (callbacks != null) advertiser?.stopAdvertisingSet(callbacks)
        advertising = false
        peer?.let { server?.cancelConnection(it) }
        resetConnection()
        events.onAppStatusChanged(false)
        return true
    }
    // BLE HID is connected by the host; keep advertising for its reconnection.
    override fun connect(device: BluetoothDevice): Boolean = registerApp()
    override fun disconnect(device: BluetoothDevice): Boolean {
        if (peer != device) return false
        server?.cancelConnection(device)
        return true
    }

    override fun sendReport(device: BluetoothDevice, id: Int, data: ByteArray): Boolean {
        if (!inputReady || peer != device || suspended || data.size != BleHidProtocol.inputSizes[id]) return false
        val characteristic = (if (protocol == 0) bootReports[id] else reports[id]) ?: return false
        val bytes = if (protocol == 0) BleHidProtocol.bootReport(id, data) ?: return false else data.copyOf()
        synchronized(lock) {
            if (subscriptionKeys[characteristic] !in subscriptions.enabled) return false
            if (notifications.size >= 128) {
                // Fail closed on transport congestion, rather than strand a pressed key/button.
                handler.post { disconnect(device) }
                return false
            }
            notifications.add(Notification(device, characteristic, bytes))
        }
        handler.post { drain() }
        return true
    }

    private fun drain() {
        val next = synchronized(lock) {
            if (inFlight != null || notifications.isEmpty() || closing) return
            notifications.removeFirst().also { inFlight = it }
        }
        if (peer != next.device || !inputReady) { synchronized(lock) { inFlight = null; notifications.clear() }; return }
        next.characteristic.value = next.bytes
        if (server?.notifyCharacteristicChanged(next.device, next.characteristic, false) != true) {
            synchronized(lock) { inFlight = null; notifications.clear() }
            disconnect(next.device)
        }
    }

    private fun resetConnection() {
        handler.removeCallbacks(checkCachedLink)
        peer = null
        inputReady = false
        protocol = 1
        suspended = false
        synchronized(lock) {
            subscriptions.beginLink()
            notifications.clear()
            inFlight = null
            reports.forEach { (id, characteristic) -> characteristic.value = ByteArray(BleHidProtocol.inputSizes.getValue(id)) }
            bootReports.forEach { (id, characteristic) -> characteristic.value = ByteArray(if (id == 1) 3 else 8) }
        }
    }
    override fun diagnostics(): String = synchronized(lock) {
        "BLE primaryName=true name=${BleHidProtocol.deviceName(android.os.Build.MODEL)} servicesReady=$servicesReady advertising=$advertising registering=$registering result=$advertisingResult inputReady=$inputReady peer=${peer?.address} subscribed=${subscriptions.enabled.size} queued=${notifications.size}"
    }
    override fun close() {
        closing = true
        if (observingBonds) {
            context.unregisterReceiver(bondReceiver)
            observingBonds = false
        }
        unregisterApp()
        server?.clearServices()
        server?.close()
        server = null
        pendingServices.clear()
        servicesReady = false
        events.onUnavailable()
    }
    private companion object {
        fun uuid(short: Int): UUID = UUID.fromString("0000%04x-0000-1000-8000-00805f9b34fb".format(short))
        val CCCD: UUID = uuid(0x2902)
    }
}

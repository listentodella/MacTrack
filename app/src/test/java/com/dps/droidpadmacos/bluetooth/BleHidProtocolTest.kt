package com.dps.droidpadmacos.bluetooth

import org.junit.Assert.*
import org.junit.Test

class BleHidProtocolTest {
    @Test fun bondedReconnectWaitsForEncryptedAccessOnEachLink() {
        val subscriptions = BleHidSubscriptions()
        subscriptions.setEnabled(BleHidSubscriptions.report(1), true)
        assertTrue(subscriptions.mouseReady)
        subscriptions.beginLink(subscriptions.enabled)
        assertFalse(subscriptions.mouseReady)
        subscriptions.confirmEncryption()
        assertTrue(subscriptions.mouseReady)
        subscriptions.beginLink()
        subscriptions.confirmEncryption()
        assertFalse(subscriptions.mouseReady)
    }

    @Test fun disabledMouseAndKeyboardOnlySubscriptionsStayDisabledOnReconnect() {
        val subscriptions = BleHidSubscriptions()
        subscriptions.setEnabled(BleHidSubscriptions.report(2), true)
        subscriptions.setEnabled(BleHidSubscriptions.boot(1), true)
        assertTrue(subscriptions.mouseReady)
        subscriptions.setEnabled(BleHidSubscriptions.boot(1), false)
        assertFalse(subscriptions.mouseReady)
        subscriptions.beginLink(subscriptions.enabled)
        subscriptions.confirmEncryption()
        assertEquals(setOf(BleHidSubscriptions.report(2)), subscriptions.enabled)
        assertFalse(subscriptions.mouseReady)
    }

    @Test fun onlyBondedLeMouseSubscriptionsCanResumeFromSystemEncryption() {
        val subscriptions = BleHidSubscriptions()
        for (mouse in listOf(BleHidSubscriptions.report(1), BleHidSubscriptions.boot(1))) {
            subscriptions.beginLink(setOf(mouse))
            assertFalse(subscriptions.mouseReady)
            assertFalse(subscriptions.awaitingCachedLeMouse(bonded = false, leOnly = true))
            assertFalse(subscriptions.awaitingCachedLeMouse(bonded = true, leOnly = false))
            assertTrue(subscriptions.awaitingCachedLeMouse(bonded = true, leOnly = true))
            subscriptions.confirmEncryption()
            assertTrue(subscriptions.mouseReady)
            assertFalse(subscriptions.awaitingCachedLeMouse(bonded = true, leOnly = true))
        }
        for (saved in listOf(emptySet(), setOf(BleHidSubscriptions.report(2)))) {
            subscriptions.beginLink(saved)
            assertFalse(subscriptions.awaitingCachedLeMouse(bonded = true, leOnly = true))
            assertFalse(subscriptions.mouseReady)
        }
    }

    @Test fun deviceNamesAreDistinctAndContainModel() {
        assertEquals("DroidPad-FRD-AL10", BleHidProtocol.deviceName("FRD-AL10"))
        assertEquals("DroidPad-SM-F900F", BleHidProtocol.deviceName("SM_F900F"))
    }
    @Test fun deviceNameFitsPrimaryAdvertisingWithHidUuid() {
        assertTrue(BleHidProtocol.deviceName("A".repeat(60)).toByteArray().size + 3 + 4 + 2 <= 31)
        assertEquals("DroidPad-Android8", BleHidProtocol.deviceName(""))
    }
    @Test fun reportSizesMatchAllExistingInputs() {
        assertEquals(mapOf(1 to 4, 2 to 8, 3 to 1, 4 to 1), BleHidProtocol.inputSizes)
    }
    @Test fun reportMapFitsOneReadOnWideBearerWithoutMtuCallback() {
        val reportMap = HidConstants.COMBINED_DESCRIPTOR
        assertTrue(reportMap.size > 22)
        assertArrayEquals(reportMap, BleHidProtocol.readValueAtOffset(reportMap, 0))
    }
    @Test fun defaultMtuHostCanReadReportMapThroughLastShortResponse() {
        val reportMap = HidConstants.COMBINED_DESCRIPTOR
        val result = mutableListOf<Byte>()
        val payloadSize = 22
        do {
            val response = BleHidProtocol.readValueAtOffset(reportMap, result.size)!!.take(payloadSize)
            result.addAll(response)
        } while (response.size == payloadSize)
        assertArrayEquals(reportMap, result.toByteArray())
    }
    @Test fun readOffsetsHandleEmptyAndInvalidRanges() {
        assertNull(BleHidProtocol.readValueAtOffset(byteArrayOf(1), -1))
        assertNull(BleHidProtocol.readValueAtOffset(byteArrayOf(1), 2))
        assertArrayEquals(byteArrayOf(), BleHidProtocol.readValueAtOffset(byteArrayOf(1), 1))
    }
    @Test fun cccdRejectsIndicationsAndMalformedWrites() {
        assertEquals(true, BleHidProtocol.notificationsEnabled(byteArrayOf(1, 0)))
        assertEquals(false, BleHidProtocol.notificationsEnabled(byteArrayOf(0, 0)))
        assertNull(BleHidProtocol.notificationsEnabled(byteArrayOf(2, 0)))
        assertNull(BleHidProtocol.notificationsEnabled(byteArrayOf(1)))
        assertNull(BleHidProtocol.notificationsEnabled(byteArrayOf(1, 1)))
    }
    @Test fun bootMouseOmitsWheelWithoutReportIdPrefix() {
        assertArrayEquals(byteArrayOf(1, 3, 4), BleHidProtocol.bootReport(1, byteArrayOf(1, 3, 4, 5)))
    }
    @Test fun bootKeyboardRetainsAllEightBytesAndCopiesInput() {
        val value = ByteArray(8) { it.toByte() }
        val boot = BleHidProtocol.bootReport(2, value)!!
        assertArrayEquals(value, boot)
        boot[0] = 99
        assertEquals(0, value[0].toInt())
    }
    @Test fun bootModeRejectsConsumerAndMalformedReports() {
        assertNull(BleHidProtocol.bootReport(3, byteArrayOf(0)))
        assertNull(BleHidProtocol.bootReport(1, byteArrayOf(0)))
    }
}

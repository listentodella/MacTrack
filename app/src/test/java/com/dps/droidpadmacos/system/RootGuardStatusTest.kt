package com.dps.droidpadmacos.system

import org.junit.Assert.*
import org.junit.Test

class RootGuardStatusTest {
    @Test fun idleHelperIsAvailableWithoutClaimingProtection() {
        val status = RootGuardStatus.parse("1000 0\n".padEnd(128), 1200)
        assertNotNull(status)
        assertFalse(status!!.protected)
    }

    @Test fun acceptsBothLegacyAndFixedWidthActiveStatus() {
        for (text in listOf("1000 1\n", "1000 1\n".padEnd(128))) {
            assertTrue(RootGuardStatus.parse(text, 1000)!!.protected)
        }
    }

    @Test fun staleOrPreviousBootHeartbeatIsUnavailable() {
        assertNull(RootGuardStatus.parse("1000 1", 1701))
        assertNull(RootGuardStatus.parse("200000 1", 1000))
        assertNull(RootGuardStatus.parse("0 0", 0))
        assertNull(RootGuardStatus.parse("-1 1", 1000))
    }

    @Test fun malformedOrPartialWritesCannotClaimProtection() {
        for (text in listOf("", "1000", "1000 ", "1000 x", "1000 2", "x 1", "1000 1 2", "1000 1 0 0",
            "1000 1".padEnd(129))) {
            assertNull(text, RootGuardStatus.parse(text, 1000))
        }
    }

    @Test fun backlightStatusIsOptionalForOlderHelpers() {
        assertFalse(RootGuardStatus.parse("1000 1", 1000)!!.backlightOff)
        assertFalse(RootGuardStatus.parse("1000 1 0", 1000)!!.backlightOff)
        assertTrue(RootGuardStatus.parse("1000 1 1", 1000)!!.backlightOff)
        assertFalse(RootGuardStatus.parse("1000 1 1", 1000)!!.touchPowerGuarded)
    }

    @Test fun onlyNewHelperAdvertisesGuardedTouchPower() {
        val active = RootGuardStatus.parse("1000 1 1 4".padEnd(128), 1000)!!
        assertTrue(active.touchPowerGuarded)
        assertTrue(active.backlightOff)
        assertTrue(active.protected)
        val idle = RootGuardStatus.parse("1000 0 0 4", 1000)!!
        assertTrue(idle.touchPowerGuarded)
        assertFalse(idle.backlightOff)
        for (version in listOf("0", "1", "3", "5", "unknown", "4 4")) {
            assertNull(RootGuardStatus.parse("1000 1 1 $version", 1000))
        }
    }

    @Test fun toleratesIoSchedulingButRejectsFutureRecords() {
        assertNotNull(RootGuardStatus.parse("1250 1", 1000))
        assertNull(RootGuardStatus.parse("1251 1", 1000))
    }
}

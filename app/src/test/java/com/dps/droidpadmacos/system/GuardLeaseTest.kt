package com.dps.droidpadmacos.system

import org.junit.Assert.*
import org.junit.Test

class GuardLeaseTest {
    @Test fun stalledUiCannotKeepGuardAlive() {
        val lease = GuardLease()
        assertTrue(lease.renew(1000, 1050))
        assertTrue(lease.active(2199))
        assertFalse(lease.active(2201))
        assertFalse(lease.renew(1000, 2300))
        assertFalse(lease.active(2300))
    }

    @Test fun futureAndNegativeTimestampsCannotAcquireLease() {
        val lease = GuardLease()
        assertFalse(lease.renew(5000, 1000))
        assertFalse(lease.renew(-1, 1000))
        assertFalse(lease.active(1000))
    }

    @Test fun clearImmediatelyReleasesLease() {
        val lease = GuardLease()
        assertTrue(lease.renew(1000, 1000))
        lease.clear()
        assertFalse(lease.active(1000))
    }
}

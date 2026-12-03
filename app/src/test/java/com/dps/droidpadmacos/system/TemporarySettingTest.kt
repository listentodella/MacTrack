package com.dps.droidpadmacos.system

import org.junit.Assert.*
import org.junit.Test

class TemporarySettingTest {
    private class MemoryStore(var value: String? = "1") : TemporarySetting.Store {
        var journal: String? = null
        var rejectWrites = false
        var rejectSave = false
        val writes = mutableListOf<String>()
        override fun read(): String? = value
        override fun write(value: String) {
            writes += value
            if (!rejectWrites) this.value = value
        }
        override fun saved(): String? = journal
        override fun save(value: String) {
            if (rejectSave) throw java.io.IOException("storage denied")
            journal = value
        }
        override fun clear() { journal = null }
    }

    @Test fun activeSessionDisablesAndExitRestores() {
        val store = MemoryStore()
        val session = TemporarySetting(store)
        assertTrue(session.acquire())
        assertEquals("0", store.value)
        assertEquals("1", store.journal)
        assertTrue(session.acquire())
        assertEquals(listOf("0"), store.writes)
        session.close()
        assertEquals("1", store.value)
        assertNull(store.journal)
        session.close()
        assertEquals(listOf("0", "1"), store.writes)
    }

    @Test fun disabledMissingAndUnknownSettingsAreUntouched() {
        for (value in listOf(null, "null", "0", "2")) {
            val store = MemoryStore(value)
            val session = TemporarySetting(store)
            assertFalse(session.acquire())
            session.close()
            assertEquals(value, store.value)
            assertTrue(store.writes.isEmpty())
            assertNull(store.journal)
        }
    }

    @Test fun supervisorCanRecoverAfterWorkerDeath() {
        val store = MemoryStore()
        TemporarySetting(store).acquire()
        TemporarySetting(store).close()
        assertEquals("1", store.value)
        assertNull(store.journal)
    }

    @Test fun failedRestoreRetainsJournalForLaterRecovery() {
        val store = MemoryStore()
        val session = TemporarySetting(store)
        session.acquire()
        store.rejectWrites = true
        assertThrows(IllegalStateException::class.java) { session.close() }
        assertEquals("1", store.journal)
        store.rejectWrites = false
        TemporarySetting(store).close()
        assertEquals("1", store.value)
        assertNull(store.journal)
    }

    @Test fun externalChangesAreNotOverwrittenAtExit() {
        val store = MemoryStore()
        val session = TemporarySetting(store)
        session.acquire()
        store.value = "2"
        session.close()
        assertEquals("2", store.value)
        assertEquals(listOf("0"), store.writes)
        assertNull(store.journal)
    }

    @Test fun failedJournalWriteCannotModifySystemSetting() {
        val store = MemoryStore().apply { rejectSave = true }
        assertThrows(java.io.IOException::class.java) { TemporarySetting(store).acquire() }
        assertTrue(store.writes.isEmpty())
        assertEquals("1", store.value)
    }

    @Test fun ignoredDisableWriteDoesNotClaimProtection() {
        val store = MemoryStore().apply { rejectWrites = true }
        val session = TemporarySetting(store)
        assertThrows(IllegalStateException::class.java) { session.acquire() }
        assertFalse(session.acquired())
        assertEquals("1", store.value)
        assertNull(store.journal)
    }
}

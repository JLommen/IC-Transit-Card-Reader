package com.example.iccardbalance

import org.junit.Assert.assertEquals
import org.junit.Test

/** Placeholder so the unit-test task has something to run; replace with real parser tests. */
class SanityTest {
    @Test
    fun nfcStatusValues() {
        assertEquals(3, NfcStatus.entries.size)
    }
}

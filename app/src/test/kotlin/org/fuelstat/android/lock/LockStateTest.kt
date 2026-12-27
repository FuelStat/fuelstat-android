package org.fuelstat.android.lock

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LockStateTest {
    private val open = LockState().configured(true, LockDelay.ONE_MINUTE).unlocked()

    @Test
    fun `covered and secure until the settings are known`() {
        assertTrue(LockState().covered)
        assertTrue(LockState().secure)
        assertFalse(LockState().locked)
    }

    @Test
    fun `without the lock nothing is covered, also after a long time in the background`() {
        val state = LockState().configured(false, LockDelay.IMMEDIATELY).toBackground(0).toForeground(1_000_000)
        assertFalse(state.covered)
        assertFalse(state.secure)
    }

    @Test
    fun `locks at the start`() {
        assertTrue(LockState().configured(true, LockDelay.FIFTEEN_MINUTES).locked)
    }

    @Test
    fun `turning it on later does not lock at once`() {
        val state = LockState().configured(false, LockDelay.ONE_MINUTE).configured(true, LockDelay.ONE_MINUTE)
        assertFalse(state.locked)
        assertTrue(state.secure)
    }

    @Test
    fun `turning it off or signing out opens`() {
        assertFalse(LockState().configured(true, LockDelay.ONE_MINUTE).configured(false, LockDelay.ONE_MINUTE).covered)
    }

    @Test
    fun `changing the delay keeps the lock closed`() {
        assertTrue(LockState().configured(true, LockDelay.ONE_MINUTE).configured(true, LockDelay.IMMEDIATELY).locked)
    }

    @Test
    fun `locks only after the delay`() {
        assertFalse(open.toBackground(1_000).toForeground(60_999).locked)
        assertTrue(open.toBackground(1_000).toForeground(61_000).locked)
    }

    @Test
    fun `immediately means every return`() {
        val state = open.configured(true, LockDelay.IMMEDIATELY)
        assertTrue(state.toBackground(5).toForeground(5).locked)
    }

    @Test
    fun `covered while in the background`() {
        assertTrue(open.toBackground(0).covered)
        assertFalse(open.toBackground(0).toForeground(1).covered)
    }

    @Test
    fun `the first moment in the background counts`() {
        assertEquals(10, open.toBackground(10).toBackground(50).backgroundSince)
    }

    @Test
    fun `PIN screen in front of the locked app does not lock again after success`() {
        val locked = open.configured(true, LockDelay.IMMEDIATELY).toBackground(0).toForeground(1)
        // Success may arrive before or after the activity is visible again.
        assertFalse(locked.toBackground(2).unlocked().toForeground(9).covered)
        assertFalse(locked.toBackground(2).toForeground(9).unlocked().covered)
    }
}

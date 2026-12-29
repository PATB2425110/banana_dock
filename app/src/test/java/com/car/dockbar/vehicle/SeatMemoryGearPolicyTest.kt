package com.car.dockbar.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatMemoryGearPolicyTest {

    @Test
    fun allowsOnlyParkGearInRealMode() {
        assertTrue(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.PARK, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.DRIVE, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.REVERSE, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = 0x200210, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = null, simulate = false))
    }

    @Test
    fun allowsInSimulateModeForUiTesting() {
        assertTrue(SeatMemoryGearPolicy.canAdjust(rawGear = null, simulate = true))
        assertTrue(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.DRIVE, simulate = true))
    }

    @Test
    fun exposesExactBlockedHintTextAndPollInterval() {
        assertEquals("请在P档时进行调节", SeatMemoryGearPolicy.PARK_ONLY_HINT)
        assertEquals(250L, SeatMemoryGearPolicy.POPUP_POLL_INTERVAL_MS)
    }

    @Test
    fun pollSessionGateRejectsStaleGenerationAfterStopOrRestart() {
        val gate = SeatMemoryGearPolicy.PollGate()
        val gen1 = gate.startNewSession()
        assertTrue(gate.isActive(gen1))

        gate.stop()
        assertFalse(gate.isActive(gen1))

        val gen2 = gate.startNewSession()
        assertFalse(gate.isActive(gen1))
        assertTrue(gate.isActive(gen2))
    }
}

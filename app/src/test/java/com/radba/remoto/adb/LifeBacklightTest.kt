package com.radba.remoto.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LifeBacklightTest {
    @Test
    fun backlightNodeScalesAndFloors() {
        assertEquals(255, backlightNodeValue(100))
        assertEquals(127, backlightNodeValue(50))
        assertEquals(178, backlightNodeValue(70))
        // Floor: even 0% request (clamped to 10%) must never vanish the image.
        assertTrue(backlightNodeValue(0) in 26..30)
        assertTrue(backlightNodeValue(10) in 26..30)
        assertEquals(255, backlightNodeValue(999))
    }

    @Test
    fun cpuCapSnapsDownToAdvertisedSteps() {
        val freqs = listOf(100, 250, 500, 666, 1000, 1200, 1296, 1464)
        assertEquals(0, snapCpuCapMhz(0, freqs))
        assertEquals(0, snapCpuCapMhz(1464, freqs))
        assertEquals(0, snapCpuCapMhz(9999, freqs))
        assertEquals(1000, snapCpuCapMhz(1000, freqs))
        assertEquals(1000, snapCpuCapMhz(1100, freqs))
        assertEquals(100, snapCpuCapMhz(50, freqs))
        assertEquals(0, snapCpuCapMhz(1000, emptyList()))
    }
}

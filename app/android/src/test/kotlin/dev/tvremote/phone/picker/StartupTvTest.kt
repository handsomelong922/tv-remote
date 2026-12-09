package dev.tvremote.phone.picker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartupTvTest {
    private val saved = listOf("192.168.1.23", "192.168.1.27")

    @Test fun connectsOnlyTheChosenSavedTv() {
        assertEquals(saved[1], startupTv(saved[1], saved, launcher = true))
        assertNull(startupTv("", saved, launcher = true))
        assertNull(startupTv("192.168.1.5", saved, launcher = true))
    }

    @Test fun skipsSharesAndOtherNonLauncherEntries() {
        assertNull(startupTv(saved[1], saved, launcher = false))
    }
}

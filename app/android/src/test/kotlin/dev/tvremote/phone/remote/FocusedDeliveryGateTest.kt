package dev.tvremote.phone.remote

import org.junit.Assert.*
import org.junit.Test

class FocusedDeliveryGateTest {
    @Test fun waitingForAnEditPreventsOverlappingSends() {
        val gate = FocusedDeliveryGate()
        val edit = gate.begin()!!
        assertFalse(gate.ready)
        assertNull(gate.begin())
        assertTrue(gate.finish(edit, confirmed = true, couldHaveWritten = true))
        assertTrue(gate.ready)
    }

    @Test fun uncertainResultIsNotBlindlyRetried() {
        val gate = FocusedDeliveryGate()
        assertTrue(gate.finish(gate.begin()!!, confirmed = false, couldHaveWritten = true))
        assertNull(gate.begin())
        gate.reset()
        assertTrue(gate.ready)
    }

    @Test fun newExplicitAsciiIsIndependentButCannotOvertakePendingWrite() {
        val gate = FocusedDeliveryGate()
        val ticket = gate.begin()!!
        assertFalse(gate.allowsManualAscii("ABC123"))
        assertTrue(gate.finish(ticket, confirmed = false, couldHaveWritten = true))
        assertFalse(gate.ready)
        assertTrue(gate.allowsManualAscii("ABC123"))
        assertFalse(gate.allowsManualAscii("中文"))
        assertFalse(gate.allowsManualAscii(""))
    }

    @Test fun definitelyUnsentEditCanBeRetriedAndPriorAckCannotFinishNewEdit() {
        val gate = FocusedDeliveryGate()
        val old = gate.begin()!!
        assertTrue(gate.finish(old, confirmed = false, couldHaveWritten = false))
        val next = gate.begin()!!
        assertFalse(gate.finish(old, confirmed = true, couldHaveWritten = true))
        assertFalse(gate.ready)
        assertTrue(gate.finish(next, confirmed = true, couldHaveWritten = true))
    }
}

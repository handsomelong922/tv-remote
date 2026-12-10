package dev.tvremote.phone.remote

import org.junit.Assert.*
import org.junit.Test

class FocusedDeliveryGateTest {
    @Test fun waitingForAnEditPreventsOverlappingSends() {
        val gate = FocusedDeliveryGate()
        val edit = gate.beginLive("", "你")!!
        assertFalse(gate.ready)
        assertNull(gate.beginLive("", "你"))
        assertTrue(gate.finish(edit, confirmed = true, couldHaveWritten = true, target = "你"))
        assertTrue(gate.ready)
    }

    @Test fun uncertainLiveEditBlocksBlindRetryButAllowsAChangedTargetToReconcile() {
        val gate = FocusedDeliveryGate()
        val first = gate.beginLive("", "你")!!
        assertTrue(gate.finish(first, confirmed = false, couldHaveWritten = true, target = "你"))
        assertFalse(gate.ready)
        assertTrue(gate.uncertain)
        assertNull(gate.beginLive("", "你")) // same target: never resend without a fresh edit
        assertNull(gate.beginManual()) // manual mode must not bypass an unresolved live write

        val recovery = gate.beginLive("你", "你好")!!
        assertEquals(listOf("", "你"), recovery.reconcile!!.candidates)
        assertTrue(gate.finish(recovery, confirmed = false, couldHaveWritten = false, target = "你好"))
        assertTrue(gate.uncertain)
        assertEquals(listOf("", "你"), gate.uncertainEdit!!.candidates) // NOT_STARTED preserves both possible TV states

        val retryWithNewEdit = gate.beginLive("你好", "你")!!
        assertEquals(listOf("", "你"), retryWithNewEdit.reconcile!!.candidates)
        assertTrue(gate.finish(retryWithNewEdit, confirmed = true, couldHaveWritten = true, target = "你"))
        assertFalse(gate.uncertain)
        assertTrue(gate.ready)
    }

    @Test fun definitelyUnsentEditCanBeRetriedAndPriorAckCannotFinishNewEdit() {
        val gate = FocusedDeliveryGate()
        val old = gate.beginLive("", "你")!!
        assertTrue(gate.finish(old, confirmed = false, couldHaveWritten = false, target = "你"))
        val next = gate.beginLive("", "你")!!
        assertFalse(gate.finish(old, confirmed = true, couldHaveWritten = true, target = "你"))
        assertFalse(gate.ready)
        assertTrue(gate.finish(next, confirmed = true, couldHaveWritten = true, target = "你"))
    }

    @Test fun anUncertainWriteNeverDropsItsOriginalCandidateWhenAReconcileIsAlsoUncertain() {
        val gate = FocusedDeliveryGate()
        val first = gate.beginLive("前缀", "前缀你")!!
        assertTrue(gate.finish(first, confirmed = false, couldHaveWritten = true, target = "前缀你"))
        val recovery = gate.beginLive("前缀你", "前缀好")!!
        assertTrue(gate.finish(recovery, confirmed = false, couldHaveWritten = true, target = "前缀好"))
        assertEquals(listOf("前缀", "前缀你", "前缀好"), gate.uncertainEdit!!.candidates)
    }
}

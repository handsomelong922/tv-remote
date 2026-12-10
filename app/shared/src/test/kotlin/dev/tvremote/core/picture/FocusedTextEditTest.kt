package dev.tvremote.core.picture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class FocusedTextEditTest {
    @Test fun sendsOriginalSuffixAndReplacementAsUtf8WithByteLengths() {
        val old = "𠀀🙂"
        val typed = "你好,TV123!"
        val packet = ByteBuffer.wrap(FocusedTextEdit.packet(old, typed, listOf("备选", "你"))!!)
        fun read() = ByteArray(packet.int).also { packet.get(it) }.toString(Charsets.UTF_8)
        assertEquals(old, read())
        assertEquals(typed, read())
        assertEquals(2, packet.int)
        assertEquals("备选", read())
        assertEquals("你", read())
        assertEquals(0, packet.remaining())
    }

    @Test fun emptyOrOversizedPayloadsAreNotSent() {
        assertNull(FocusedTextEdit.packet("", ""))
        assertNull(FocusedTextEdit.packet("", "汉".repeat(22000)))
        assertNull(FocusedTextEdit.packet("", "", listOf("汉".repeat(22000))))
    }

    @Test fun packetWithoutReconciliationCandidatesHasAnEmptyCandidateList() {
        val packet = ByteBuffer.wrap(FocusedTextEdit.packet("前", "后")!!)
        fun read() = ByteArray(packet.int).also { packet.get(it) }.toString(Charsets.UTF_8)
        assertEquals("前", read())
        assertEquals("后", read())
        assertEquals(0, packet.int)
        assertEquals(0, packet.remaining())
    }

    @Test fun emptyCandidateHasItsOwnLengthFrame() {
        val packet = ByteBuffer.wrap(FocusedTextEdit.packet("你", "", listOf(""))!!)
        assertEquals("你", ByteArray(packet.int).also { packet.get(it) }.toString(Charsets.UTF_8))
        assertEquals("", ByteArray(packet.int).also { packet.get(it) }.toString(Charsets.UTF_8))
        assertEquals(1, packet.int)
        assertEquals(0, packet.int)
        assertEquals(0, packet.remaining())
    }

    @Test fun candidateLengthHeadersCountTowardThePacketLimit() {
        val fullFrame = "x".repeat(65536)
        assertNull(FocusedTextEdit.packet("", "", listOf(fullFrame, fullFrame, fullFrame, fullFrame)))
    }
}

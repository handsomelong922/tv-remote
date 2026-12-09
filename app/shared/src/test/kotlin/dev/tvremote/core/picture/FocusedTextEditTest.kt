package dev.tvremote.core.picture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class FocusedTextEditTest {
    @Test fun sendsOriginalSuffixAndReplacementAsUtf8WithByteLengths() {
        val old = "𠀀🙂"
        val typed = "你好,TV123!"
        val packet = ByteBuffer.wrap(FocusedTextEdit.packet(old, typed)!!)
        fun read() = ByteArray(packet.int).also { packet.get(it) }.toString(Charsets.UTF_8)
        assertEquals(old, read())
        assertEquals(typed, read())
        assertEquals(0, packet.remaining())
    }

    @Test fun emptyOrOversizedPayloadsAreNotSent() {
        assertNull(FocusedTextEdit.packet("", ""))
        assertNull(FocusedTextEdit.packet("", "汉".repeat(22000)))
    }
}

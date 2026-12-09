package dev.tvremote.core.picture

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlTypingTest {
    @Test fun englishNumbersAndAsciiPunctuationUseTheOriginalTextPacket() {
        val payload = "abc 123!?".toByteArray()
        val b = ByteBuffer.wrap(ControlTyping.text("abc 123!?"))
        assertEquals(1, b.get().toInt())
        assertEquals(payload.size, b.int)
        assertArrayEquals(payload, ByteArray(b.remaining()).also { b.get(it) })
    }

    @Test fun hanAndOtherUnicodeUseOneNativePastePacket() {
        val text = "中文𠀀,123☀🙂"
        val b = ByteBuffer.wrap(ControlTyping.text(text))
        assertEquals(9, b.get().toInt())
        assertEquals(0L, b.long)
        assertEquals(1, b.get().toInt())
        assertEquals(text.toByteArray(Charsets.UTF_8).size, b.int)
        assertEquals(text, ByteArray(b.remaining()).also { b.get(it) }.toString(Charsets.UTF_8))
    }

    @Test fun settingClipboardWithoutPastingIsUnchanged() {
        val b = ByteBuffer.wrap(ControlTyping.clipboard("汉", false))
        assertEquals(9, b.get().toInt())
        assertEquals(0L, b.long)
        assertEquals(0, b.get().toInt())
        assertEquals(3, b.int)
    }
}

package dev.tvremote.phone.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImeCommitTest {
    @Test fun pinyinIsNotDeliveredButSelectedHanIs() {
        assertNull(committedImeText("n", 0, 1))
        assertNull(committedImeText("ni", 0, 2))
        assertEquals("你", committedImeText("你", -1, -1))
    }

    @Test fun keyboardClipboardAndAsciiAreDeliveredWithoutComposition() {
        assertEquals("你好，TV123！", committedImeText("你好，TV123！", -1, -1))
        assertEquals("abc123", committedImeText("abc123", -1, -1))
    }

    @Test fun composingSuffixAndCommittedDeletionStayDistinct() {
        assertNull(committedImeText("你好shi", 2, 5))
        assertEquals("", committedImeText("", -1, -1))
        assertEquals("你", committedImeText("你", 1, 1))
    }
}

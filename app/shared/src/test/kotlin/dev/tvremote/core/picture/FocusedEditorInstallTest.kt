package dev.tvremote.core.picture

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class FocusedEditorInstallTest {
    private val payload = "editor fixture".toByteArray()

    @Test fun validCacheNeverUploadsAgain() {
        val path = FocusedEditorInstall.verifiedPath(payload, { payload.copyOf() }, { _, _ -> fail("already verified"); false }, { true })
        assertTrue(path.startsWith("/data/local/tmp/tvr-helper-editor-"))
    }

    @Test fun damagedCacheIsReplacedAndVerifiedBeforeUse() {
        val events = mutableListOf<String>()
        val path = FocusedEditorInstall.verifiedPath(payload, {
            events.add("read")
            if ("write" in events) payload.copyOf() else ByteArray(payload.size)
        }, { _, bytes -> assertArrayEquals(payload, bytes); events.add("write"); true }, { true })
        assertTrue(path.endsWith(".jar"))
        assertEquals(listOf("read", "write", "read"), events)
    }

    @Test fun incompleteTransferAndMismatchedReadbackBothPreventLaunch() {
        assertThrows(IOException::class.java) {
            FocusedEditorInstall.verifiedPath(payload, { null }, { _, _ -> false }, { true })
        }
        assertThrows(IOException::class.java) {
            FocusedEditorInstall.verifiedPath(payload, { ByteArray(payload.size) }, { _, _ -> true }, { true })
        }
    }

    @Test fun expiredEditDoesNotUpload() {
        assertThrows(IOException::class.java) {
            FocusedEditorInstall.verifiedPath(payload, { fail("expired"); null }, { _, _ -> fail("expired"); false }, { false })
        }
    }

    @Test fun readsMultiplePacketsAndRejectsShortOrOverlongCopies() {
        fun through(bytes: ByteArray, expected: Int): ByteArray? {
            var at = 0
            return FocusedEditorInstall.readExact(expected, { 100 }) { buf, start, _, _ ->
                if (at == bytes.size) -1 else { buf[start] = bytes[at++]; 1 }
            }
        }
        assertArrayEquals(payload, through(payload, payload.size))
        assertNull(through(payload, payload.size - 1))
        assertNull(through(payload, payload.size + 1))
        assertNull(FocusedEditorInstall.readExact(payload.size, { 1 }) { _, _, _, _ -> 0 })
    }
}

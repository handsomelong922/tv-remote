package dev.tvremote.phone.remote

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class AdbImeManualTest {
    private val token = "12345678-1234-1234-1234-1234567890ab"
    private val encode = { bytes: ByteArray -> Base64.getUrlEncoder().encodeToString(bytes) }
    private fun result(s: String) = "Broadcasting: Intent { ... }\r\nBroadcast completed: result=0, data=\"$s\"\r\n"

    @Test fun sendsUnicodeOnceAndVerifiesWithoutEchoingTextOrSubmitting() {
        val draft = "你好ABC🙂 ';\"$"
        val got = mutableListOf<String>()
        val responses = listOf("field:$token", "submitted", "confirmed").iterator()
        assertEquals(AdbImeManual.Result.CONFIRMED, AdbImeManual.send(draft, encode, { true }) {
            got += it
            result(responses.next())
        })
        assertEquals(3, got.size)
        assertTrue(got[0].endsWith("--es op probe"))
        assertTrue(got[1].endsWith("--es op commit --es field $token --es body ${encode(draft.toByteArray())}"))
        assertFalse(got[1].contains(draft))
        assertTrue(got[2].endsWith("--es op verify --es field $token"))
    }

    @Test fun transportOrUnverifiedReceiptDoesNotDispatchAgain() {
        repeat(2) { i ->
            var calls = 0
            val status = AdbImeManual.send("中文", encode, { true }) {
                when (++calls) {
                    1 -> result("field:$token")
                    2 -> if (i == 0) throw java.io.IOException("link down") else result("submitted")
                    3 -> result("not_confirmed")
                    else -> fail("replayed").let { "" }
                }
            }
            assertEquals(AdbImeManual.Result.UNCERTAIN, status)
            assertEquals(2 + i, calls)
        }
    }

    @Test fun staleTokenAndCancellationNeverWrite() {
        var calls = 0
        assertEquals(AdbImeManual.Result.CANCELED, AdbImeManual.send("中", encode, { calls == 0 }) {
            ++calls
            result("field:$token")
        })
        assertEquals(1, calls)
        assertEquals(AdbImeManual.Result.NO_FIELD, AdbImeManual.send("中", encode, { true }) {
            assertTrue(it.endsWith(" probe"))
            result("field:bad")
        })
    }

    @Test fun rejectsInvalidBase64ControlAndOversizeWithoutShell() {
        listOf("", "a\nb", "你".repeat(1500)).forEach { draft ->
            assertEquals(AdbImeManual.Result.INVALID, AdbImeManual.send(draft, encode, { true }) { error("shell must not open") })
        }
        assertEquals(AdbImeManual.Result.INVALID, AdbImeManual.send("中", { ";echo x" }, { true }) { error("shell must not open") })
    }
}

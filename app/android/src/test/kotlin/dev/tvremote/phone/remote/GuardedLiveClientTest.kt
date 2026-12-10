package dev.tvremote.phone.remote

import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class GuardedLiveClientTest {
    private val token = "12345678-1234-1234-1234-1234567890ab"
    private fun wire(s: String): String = "Broadcast completed: result=0, data=\"$s\"\n"
    private fun client(shell: (String) -> String) =
        GuardedLiveClient(shell, { Base64.getUrlEncoder().encodeToString(it) }, {})

    @Test fun longDraftDeletionAndRetypingKeepAnOrderedSession() {
        val writes = mutableListOf<String>()
        val x = client {
            when {
                it.endsWith("live_begin") -> wire("session:$token")
                it.contains("live_send") -> {
                    writes += it
                    wire("submitted")
                }
                else -> wire("confirmed")
            }
        }
        val draft = "中文123🙂".repeat(200)
        for (text in listOf(draft, draft.removeSuffix("🙂"), "", "重输")) {
            assertEquals(GuardedLiveClient.Result.APPLIED, x.update(text) { true })
        }
        assertEquals(4, writes.size)
        assertTrue(writes[2].contains("--es step 3 --es body -"))
        assertTrue(writes[3].contains("--es step 4"))
    }

    @Test fun failedDispatchReceiptIsNotReplayedAndNextDraftStaysUnsynced() {
        var writes = 0
        val x = client {
            when {
                it.endsWith("live_begin") -> wire("session:$token")
                it.contains("live_send") -> { writes++; throw java.io.IOException("lost ACK") }
                else -> wire("waiting")
            }
        }
        assertEquals(GuardedLiveClient.Result.UNCERTAIN, x.update("中文") { true })
        assertEquals(GuardedLiveClient.Result.UNCERTAIN, x.update("中") { true })
        assertEquals(1, writes)
    }

    @Test fun changedSuffixUsesSeparatelyConfirmedDeleteAndAppend() {
        val body = mutableListOf<String>()
        val x = client {
            when {
                it.endsWith("live_begin") -> wire("session:$token")
                it.contains("live_send") -> {
                    body += String(Base64.getUrlDecoder().decode(it.substringAfter("--es body ")), Charsets.UTF_8)
                    wire("submitted")
                }
                else -> wire("confirmed")
            }
        }
        assertEquals(GuardedLiveClient.Result.APPLIED, x.update("中文甲") { true })
        assertEquals(GuardedLiveClient.Result.APPLIED, x.update("中文乙") { true })
        assertEquals(listOf("中文甲", "中文", "中文乙"), body)
    }

    @Test fun noWriteOnAnIneligibleEditor() {
        val x = client {
            assertTrue(it.endsWith("live_begin"))
            wire("no_field")
        }
        assertEquals(GuardedLiveClient.Result.NOT_READY, x.update("中文") { true })
    }
}

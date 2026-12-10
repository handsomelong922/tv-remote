package dev.tvremote.core.picture

import dev.tvremote.core.adb.Adb
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/** Acknowledgement from the focused TV editor, not just from the ADB socket. */
enum class FocusedTextResult { INSERTED, NOT_STARTED, BLOCKED, UNCONFIRMED }

internal object FocusedTextEdit {
    private const val LIMIT = 65536

    fun packet(previous: String, typed: String): ByteArray? {
        val old = previous.toByteArray(Charsets.UTF_8)
        val add = typed.toByteArray(Charsets.UTF_8)
        if (old.size > LIMIT || add.size > LIMIT || old.isEmpty() && add.isEmpty()) return null
        return ByteBuffer.allocate(8 + old.size + add.size).putInt(old.size).put(old).putInt(add.size).put(add).array()
    }

    fun apply(adb: Adb, bytes: ByteArray, previous: String, typed: String, live: Boolean = false, recent: () -> Boolean): FocusedTextResult {
        val packet = packet(previous, typed) ?: return FocusedTextResult.NOT_STARTED
        var attempted = false
        return try {
            val jar = FocusedEditorInstall.verifiedPath(bytes,
                { path -> readHelper(adb, path, bytes.size) },
                { path, payload -> adb.put(path, payload) },
                recent
            )
            if (!recent()) return FocusedTextResult.NOT_STARTED
            adb.exec("CLASSPATH=$jar app_process / dev.tvremote.focused.FocusedText${if (live) " live" else ""} 2>/dev/null").use { stream ->
                if (!recent()) return FocusedTextResult.NOT_STARTED
                attempted = true
                stream.write(packet)
                val out = ByteArray(32)
                var read = 0
                val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (read < out.size) {
                    val left = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime())
                    if (left < 1) break
                    val n = stream.read(out, read, out.size - read, left)
                    if (n <= 0) break
                    read += n
                    if ((0 until read).any { out[it] == 10.toByte() }) break
                }
                when (out.decodeToString(0, read).trim()) {
                    "inserted" -> FocusedTextResult.INSERTED
                    "not_started" -> FocusedTextResult.NOT_STARTED
                    "blocked" -> FocusedTextResult.BLOCKED
                    else -> FocusedTextResult.UNCONFIRMED
                }
            }
        } catch (e: Exception) {
            if (attempted) FocusedTextResult.UNCONFIRMED else FocusedTextResult.NOT_STARTED
        }
    }
    // A cache filename is not evidence that this Android 9 device received all the bytes.
    private fun readHelper(adb: Adb, path: String, size: Int): ByteArray? {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        return adb.exec("cat $path 2>/dev/null").use { stream ->
            FocusedEditorInstall.readExact(size, { TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime()) }, stream::read)
        }
    }

}

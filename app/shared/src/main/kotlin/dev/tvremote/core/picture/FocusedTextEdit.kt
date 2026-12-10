package dev.tvremote.core.picture

import dev.tvremote.core.adb.Adb
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/** Acknowledgement from the focused TV editor, not just from the ADB socket. */
enum class FocusedTextResult { INSERTED, NOT_STARTED, BLOCKED, UNCONFIRMED }

internal object FocusedTextEdit {
    private const val LIMIT = 65536
    private const val MAX_ALTERNATIVES = 256
    private const val MAX_PACKET = LIMIT * 4

    fun packet(previous: String, typed: String): ByteArray? = packet(previous, typed, emptyList())

    fun packet(previous: String, typed: String, alternatives: List<String>): ByteArray? {
        val old = previous.toByteArray(Charsets.UTF_8)
        val add = typed.toByteArray(Charsets.UTF_8)
        if (old.size > LIMIT || add.size > LIMIT || alternatives.size > MAX_ALTERNATIVES ||
            old.isEmpty() && add.isEmpty() && alternatives.isEmpty()) return null
        val choices = alternatives.map { it.toByteArray(Charsets.UTF_8) }
        if (choices.any { it.size > LIMIT }) return null
        val size = 12L + old.size + add.size + choices.sumOf { 4L + it.size }
        if (size > MAX_PACKET) return null
        val packet = ByteBuffer.allocate(size.toInt()).putInt(old.size).put(old).putInt(add.size).put(add)
            .putInt(choices.size)
        choices.forEach { packet.putInt(it.size).put(it) }
        return packet.array()
    }

    fun apply(
        adb: Adb, bytes: ByteArray, previous: String, typed: String, recent: () -> Boolean,
        live: Boolean = false, alternatives: List<String> = emptyList()
    ): FocusedTextResult {
        val packet = packet(previous, typed, alternatives) ?: return FocusedTextResult.NOT_STARTED
        var attempted = false
        return try {
            val jar = FocusedEditorInstall.verifiedPath(bytes,
                { path -> readHelper(adb, path, bytes.size) },
                { path, payload -> adb.put(path, payload) },
                recent
            )
            if (!recent()) return FocusedTextResult.NOT_STARTED
            val mode = if (live) " live" else ""
            adb.exec("CLASSPATH=$jar app_process / dev.tvremote.focused.FocusedText$mode 2>/dev/null").use { stream ->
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

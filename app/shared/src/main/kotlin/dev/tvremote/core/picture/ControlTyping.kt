package dev.tvremote.core.picture

import java.nio.ByteBuffer

/** scrcpy control packets for typed text and the clipboard. */
internal object ControlTyping {
    fun text(t: String): ByteArray {
        val raw = t.toByteArray(Charsets.UTF_8)
        return if (t.all { it <= '\u007f' }) {
            ByteBuffer.allocate(5 + raw.size).put(1.toByte()).putInt(raw.size).put(raw).array()
        } else {
            // Use the server's native Paste (KEYCODE_PASTE), not Ctrl+V: some TV inputs turn that into a literal V.
            clipboard(raw, true)
        }
    }

    fun clipboard(t: String, paste: Boolean): ByteArray = clipboard(t.toByteArray(Charsets.UTF_8), paste)

    private fun clipboard(raw: ByteArray, paste: Boolean): ByteArray =
        ByteBuffer.allocate(14 + raw.size).put(9.toByte()).putLong(0L)
            .put((if (paste) 1 else 0).toByte()).putInt(raw.size).put(raw).array()
}

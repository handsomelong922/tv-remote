package dev.tvremote.core.picture

import java.io.IOException
import java.security.MessageDigest

/** The optional text editor has a separate, verified cache and is never launched from a partial copy. */
internal object FocusedEditorInstall {
    fun verifiedPath(
        bytes: ByteArray,
        read: (path: String) -> ByteArray?,
        upload: (path: String, bytes: ByteArray) -> Boolean,
        recent: () -> Boolean
    ): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .take(12).joinToString("") { "%02x".format(it) }
        val path = "/data/local/tmp/tvr-helper-editor-$hash.jar"
        fun requireRecent() {
            if (!recent()) throw IOException("Text edit expired")
        }
        requireRecent()
        if (read(path)?.contentEquals(bytes) != true) {
            requireRecent()
            if (!upload(path, bytes)) throw IOException("Text editor transfer failed")
            requireRecent()
            if (read(path)?.contentEquals(bytes) != true) throw IOException("Text editor copy could not be verified")
        }
        requireRecent()
        return path
    }

    /** Read exactly the expected size and then EOF. A timeout, partial file or trailing data is a cache miss. */
    fun readExact(size: Int, leftMs: () -> Long, read: (ByteArray, Int, Int, Long) -> Int): ByteArray? {
        val out = ByteArray(size + 1)
        var total = 0
        while (total < out.size) {
            val budget = leftMs()
            if (budget < 1) return null
            val n = read(out, total, out.size - total, budget)
            if (n == 0) return null
            if (n < 0) return if (total == size) out.copyOf(size) else null
            total += n
        }
        return null
    }
}

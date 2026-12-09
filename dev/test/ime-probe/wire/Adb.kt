package dev.tvremote.core.adb

import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.nio.charset.StandardCharsets.US_ASCII
import java.util.concurrent.TimeUnit

/** Test-only SDK adapter for a single, explicitly selected emulator. No discovery, external device, or auth changes. */
class Adb(private val sdkAdb: String, private val serial: String) {
    init { require(serial == "emulator-5554") }

    fun put(path: String, data: ByteArray): Boolean {
        check(path.matches(Regex("/data/local/tmp/tvr-helper-editor-[a-f0-9]{24}\\.jar")))
        val tmp = File.createTempFile("tvr-wire-", ".jar")
        return try {
            tmp.writeBytes(data)
            val push = ProcessBuilder(sdkAdb, "-s", serial, "push", tmp.path, "$path.part")
                .redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            check(push.waitFor(8, TimeUnit.SECONDS) && push.exitValue() == 0) { push.destroyForcibly(); "Emulator fixture upload failed" }
            exec("mv $path.part $path && printf ok").use { stream ->
                val reply = ByteArray(2)
                stream.read(reply, 0, 2, 2000) == 2 && reply.toString(US_ASCII) == "ok"
            }
        } finally { tmp.delete() }
    }

    fun exec(cmd: String): Stream {
        val socket = Socket(InetAddress.getLoopbackAddress(), 5037)
        try {
            socket.soTimeout = 3000
            val input = DataInputStream(socket.getInputStream())
            fun service(name: String) {
                val payload = name.toByteArray(US_ASCII)
                val output = socket.getOutputStream()
                output.write("%04x".format(payload.size).toByteArray(US_ASCII))
                output.write(payload)
                output.flush()
                val status = ByteArray(4).also(input::readFully).toString(US_ASCII)
                if (status != "OKAY") throw IOException("SDK emulator service was rejected")
            }
            service("host:transport:$serial")
            service("exec:$cmd")
            return Stream(socket, input)
        } catch (e: Exception) { socket.close(); throw e }
    }

    class Stream(private val socket: Socket, private val input: DataInputStream): Closeable {
        fun read(buf: ByteArray, off: Int, len: Int, timeoutMs: Long): Int = try {
            socket.soTimeout = timeoutMs.coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            input.read(buf, off, len)
        } catch (e: java.net.SocketTimeoutException) { 0 }
        fun write(data: ByteArray) { socket.getOutputStream().apply { write(data); flush() } }
        override fun close() = socket.close()
    }
}

package dev.tvremote.core

import dev.tvremote.core.adb.AdbPort
import dev.tvremote.core.picture.Tv
import org.junit.Assert.*
import org.junit.Test
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit

/** Exercise the same Tv.mouse* entry points as the phone pad over real loopback ADB framing.
 * Hold the first control OKAY: on a legacy (one packet per RTT) TV motion must have already arrived. */
class MouseControlTest {
    private val host = "127.0.0.19"

    @Test(timeout = 15000) fun firstMovementNeedsNoSecondRoundTripAndGesturesKeepTheirOrder() = checkMouse(false)
    @Test(timeout = 15000) fun firstMovementAfterRestCreatesTheMouseOnTheReopenedStream() = checkMouse(true)

    @Test(timeout = 15000) fun aLateAckDoesNotReplaySupersededPointerTravel() = checkMouse(false, slow = true)

    @Test(timeout = 15000) fun staleDragTravelDropsButButtonsWheelAndNewMotionKeepTheirOrder() = checkMouse(false, stale = true)

    @Test(timeout = 15000) fun closeThenReopenDiscardsRetiredPumpAndKeepsLargeFreshMovement() = checkMouse(false, reopen = true)

    @Test(timeout = 15000) fun rapidCompleteDirectionTapsUseOneWriteEachEvenBeforeAcknowledgment() = withControl { tv, read, firstAck ->
        val codes = listOf(19, 22, 22, 20, 21, 19, 19, 20, 22, 21, 20, 19)
        codes.forEach(tv::press)
        // The peer hasn't acknowledged the first write: both key events must already be on the wire.
        fun completePress(code: Int) {
            val packet = ByteBuffer.wrap(read())
            assertEquals("complete tap is exactly one ADB write", 28, packet.remaining())
            assertKey(packet, 0, code, 0)
            assertKey(packet, 1, code, 0)
        }
        completePress(codes.first())
        firstAck.countDown()
        codes.drop(1).forEach(::completePress)
    }

    @Test(timeout = 15000) fun heldDirectionDownAndRepeatsAndReleaseStaySeparate() = withControl { tv, read, firstAck ->
        fun event(action: Int, repeat: Int) {
            val packet = ByteBuffer.wrap(read())
            assertEquals(14, packet.remaining())
            assertKey(packet, action, 22, repeat)
        }
        tv.key(0, 22, 0, 0)
        event(0, 0) // observable before either repeat or release is requested
        firstAck.countDown()
        tv.key(0, 22, 1, 0); event(0, 1)
        tv.key(0, 22, 2, 0); event(0, 2)
        tv.key(1, 22, 0, 0); event(1, 0)
    }

    @Test(timeout = 15000) fun pointerStatsSeparatesWriterQueueFromStreamReadyFromWrite() {
        enumValues<TimingStage>().forEach { stage ->
            val reopen = AtomicBoolean(false)
            val waitingOpen = CountDownLatch(1)
            val open = CountDownLatch(1)
            withControl(beforeControlOpen = {
                if (reopen.get()) {
                    waitingOpen.countDown()
                    open.await(3, TimeUnit.SECONDS)
                }
            }) { tv, read, firstAck ->
                val stats = LinkedBlockingQueue<String>()
                tv.mouseStats = { stats.add(it) }
                if (stage == TimingStage.QUEUE) {
                    tv.key(0, 19, 0, 0)
                    assertKey(ByteBuffer.wrap(read()), 0, 19, 0)
                }
                if (stage == TimingStage.READY) {
                    firstAck.countDown()
                    reopen.set(true)
                    tv.rest()
                }
                tv.mouseOpen()
                tv.mouseMove(0, 0, wheel = 1)
                if (stage == TimingStage.WRITE) read()
                if (stage == TimingStage.READY) assertTrue(waitingOpen.await(3, TimeUnit.SECONDS))
                Thread.sleep(1200)
                open.countDown()
                firstAck.countDown()
                if (stage != TimingStage.WRITE) read()
                val report = requireNotNull(stats.poll(3, TimeUnit.SECONDS)) { "no pointer stats for $stage" }
                assertTrue("expected a successful legacy write on our own stream: $report",
                    "writes=1 write_fail=0 no_write=0 route=own mode=legacy_ack" in report)
                for (measured in enumValues<TimingStage>()) {
                    val ms = requireNotNull(Regex("""\b${measured.field}_ms_max=(\d+)""").find(report)) { report }.groupValues[1].toInt()
                    if (measured == stage) assertTrue("$stage stage was not measured: $report", ms >= 900)
                    else assertTrue("$measured incorrectly includes the $stage delay: $report", ms < 750)
                }
            }
        }
    }

    private enum class TimingStage(val field: String) { QUEUE("queue"), READY("ready"), WRITE("write") }

    private fun assertKey(packet: ByteBuffer, action: Int, code: Int, repeat: Int) {
        assertEquals("scrcpy INJECT_KEYCODE", 0, packet.get().toInt())
        assertEquals(action, packet.get().toInt())
        assertEquals(code, packet.int)
        assertEquals(repeat, packet.int)
        assertEquals(0, packet.int)
    }

    private fun checkMouse(rest: Boolean, slow: Boolean = false, stale: Boolean = false, reopen: Boolean = false) = withControl { tv, read, firstAck ->
        if (rest) tv.rest()
        tv.mouseOpen(); tv.mouseMove(9, -2)
        val first = read(); val b = ByteBuffer.wrap(first)
        assertEquals("UHID_CREATE before input even on the new stream", 12, b.get().toInt())
        assertEquals(1, b.short.toInt()); b.position(7)
        val len = b.get().toInt() and 255; b.position(b.position() + len)
        val desc = b.short.toInt() and 65535; b.position(b.position() + desc)
        if (slow) {
            // The sender's old 3-second get(timeout) left an extra frozen batch on the I/O queue.
            // Move then reverse while our first WRTE is unacknowledged. The original move
            // is stale; keep only the recent reverse movement and wheel on recovery.
            tv.mouseMove(21, 0); Thread.sleep(3300); tv.mouseMove(-21, 0, 0, 1)
            firstAck.countDown()
            var done = false
            var travel = 0
            while (!done) {
                val packet = ByteBuffer.wrap(read())
                while (packet.hasRemaining()) {
                    assertEquals(13, packet.get().toInt()); packet.short; packet.short; packet.get()
                    val dx = packet.get().toInt(); packet.get()
                    assertTrue("stale intermediate movement $dx", dx <= 0)
                    travel += dx
                    if (packet.get().toInt() == 1) done = true
                }
            }
            assertEquals(-21, travel)
            return@withControl
        }
        assertEquals("first movement must not wait for a separate ADB OKAY", 9, b.remaining())
        val report = ByteArray(9); b.get(report)
        assertArrayEquals(byteArrayOf(13,0,1,0,4,0,9,-2,0), report)
        if (stale) {
            // A real pause in ACKs must not send old relative travel as a jump; button and
            // wheel events stay ordered. Normal keys sharing the same writer still go through.
            tv.mouseMove(0, 0, 1)
            tv.mouseMove(900, -900, 1)
            tv.mouseMove(0, 0, 0)
            tv.mouseMove(0, 0, 0, -1)
            tv.press(66)
            Thread.sleep(600)
            tv.mouseMove(9, 2)
            firstAck.countDown()
            val key = ByteBuffer.wrap(read())
            assertEquals(28, key.remaining())
            assertKey(key, 0, 66, 0); assertKey(key, 1, 66, 0)
            val next = ArrayList<Byte>()
            while (next.size < 27) next.addAll(read().toList())
            assertArrayEquals(byteArrayOf(13,0,1,0,4,1,0,0,0, 13,0,1,0,4,0,0,0,0,
                13,0,1,0,4,0,9,2,-1), next.toByteArray())
            return@withControl
        }
        if (reopen) {
            tv.mouseMove(100, 0)
            tv.mouseClose()
            tv.mouseOpen()
            tv.mouseMove(401, -140)
            firstAck.countDown()
            assertArrayEquals(byteArrayOf(14,0,1), read())
            val next = read()
            assertArrayEquals(first.copyOfRange(0, first.size - 9), next.copyOfRange(0, next.size - 36))
            val reports = next.copyOfRange(next.size - 36, next.size).toList().chunked(9)
            assertEquals(401, reports.sumOf { it[6].toInt() })
            assertEquals(-140, reports.sumOf { it[7].toInt() })
            return@withControl
        }
        tv.mouseMove(0, 0, 1); tv.mouseMove(12, 3, 1); tv.mouseMove(0, 0, 0); tv.mouseMove(0, 0, 0, -1)
        firstAck.countDown()
        val next = ArrayList<Byte>()
        while (next.size < 36) next.addAll(read().toList())
        assertArrayEquals(byteArrayOf(13,0,1,0,4,1,0,0,0, 13,0,1,0,4,1,12,3,0,
            13,0,1,0,4,0,0,0,0, 13,0,1,0,4,0,0,0,-1), next.toByteArray())
        tv.mouseClose()
        assertArrayEquals(byteArrayOf(14,0,1), read())
    }

    private fun withControl(beforeControlOpen: () -> Unit = {}, body: (Tv, () -> ByteArray, CountDownLatch) -> Unit) {
        val writes = LinkedBlockingQueue<ByteArray>()
        val ready = CountDownLatch(1)
        val firstAck = CountDownLatch(1)
        val dir = Files.createTempDirectory("mouse-control").toFile()
        ServerSocket(0, 4, InetAddress.getByName(host)).use { server ->
            AdbPort.remember(dir, host, server.localPort)
            Thread {
                while (!server.isClosed) {
                    val s = try { server.accept() } catch (_: Exception) { break }
                    Thread { s.use { try { peer(it, writes, firstAck, beforeControlOpen) } catch (_: java.io.IOException) {} } }.apply { isDaemon = true }.start()
                }
            }.apply { isDaemon = true }.start()
            val tv = Tv(dir, { byteArrayOf(1) }, host, null, 0, 0, false, object : Tv.Listener {
                override fun onStatus(key: String, detail: String) { if (key == "live") ready.countDown() }
                override fun wantsNetwork() = false
                override fun onNetwork(mac: String, lan: String, tailscale: String) {}
                override fun onVideoSize(w: Int, h: Int) {}
            })
            fun read() = requireNotNull(writes.poll(4, TimeUnit.SECONDS)) { "no control write" }
            try {
                assertTrue("control not ready", ready.await(6, TimeUnit.SECONDS))
                body(tv, ::read, firstAck)
            } finally {
                firstAck.countDown(); tv.mouseClose(); tv.stop(); AdbPort.remember(dir, host, 5555)
            }
        }
    }

    private fun peer(s: Socket, writes: LinkedBlockingQueue<ByteArray>, firstAck: CountDownLatch, beforeControlOpen: () -> Unit) {
        val input = DataInputStream(s.getInputStream())
        val ctl = mutableSetOf<Int>()
        fun send(cmd: Int, remote: Int, local: Int, data: ByteArray = ByteArray(0)) {
            val b = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(cmd).putInt(remote).putInt(local).putInt(data.size).putInt(data.sumOf { it.toInt() and 255 }).putInt(cmd.inv()).put(data)
            s.getOutputStream().write(b.array())
        }
        while (true) {
            val head = ByteArray(24); input.readFully(head)
            val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = b.int; val local = b.int; b.int
            val data = ByteArray(b.int); input.readFully(data); val remote = local + 10
            when (cmd) {
                0x4e584e43 -> send(cmd, 0x01000000, 4096, "device::\u0000".toByteArray())
                0x4e45504f -> {
                    val line = String(data, Charsets.UTF_8)
                    if (line.startsWith("localabstract:")) beforeControlOpen()
                    send(0x59414b4f, remote, local)
                    if (line.startsWith("localabstract:")) {
                        ctl.add(local); send(0x45545257, remote, local, byteArrayOf(0))
                    } else if (!line.startsWith("shell:CLASSPATH=")) {
                        send(0x45545257, remote, local, "Fixture#tvr-sep#28#tvr-sep#1#tvr-sep##tvr-sep##tvr-sep#".toByteArray())
                        send(0x45534c43, remote, local)
                    }
                }
                0x45545257 -> { if (local in ctl) { writes.put(data); firstAck.await(5, TimeUnit.SECONDS) }; send(0x59414b4f, remote, local) }
                0x45534c43 -> ctl.remove(local)
            }
        }
    }
}

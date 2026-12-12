package dev.tvremote.core.ontv

import org.junit.Assert.*
import org.junit.Test

class PanelBrightnessTest {
    private class Device(
        var brand: String = "Android", var model: String = "TV", var manufacturer: String = "Android",
        var mode: String = "0", var level: String = "128", var mi: String = "null", var extra: String = "null",
        var panel: String = "255", var device: String = "", var api: String = "", var build: String = "", var saved: String = "null", var failWrite: Boolean = false
    ) {
        val writes = mutableListOf<String>()
        fun shell(cmd: String): String {
            if (cmd == PanelBrightness.PROBE) return listOf(brand,model,manufacturer,mode,level,mi,extra,device,api,build,"",saved,panel).joinToString("\n")
            writes.add(cmd)
            if (failWrite) return "Permission denied"
            val value = cmd.substringAfterLast(' ')
            when {
                cmd.contains("xiaomi_picture_backlight") -> extra = value
                cmd.contains("picture_backlight") -> mi = value
                cmd.contains("screen_brightness") -> level = value
                else -> error("unexpected command")
            }
            return ""
        }
    }

    @Test fun androidReadsWithoutWritingAndUsesManualBrightnessOnly() {
        val d = Device()
        val before = PanelBrightness.read(d::shell)!!
        assertEquals(50, before.percent)
        assertTrue(d.writes.isEmpty())
        assertEquals(40, PanelBrightness.set(d::shell, before, 40)?.percent)
        assertEquals("102", d.level)
        assertTrue(d.writes.single().contains("system screen_brightness 102"))
        d.mode = "1"
        assertNull(PanelBrightness.set(d::shell, before, 90))
        assertEquals(1, d.writes.size)
    }

    @Test fun xiaomiUsesOnlyExistingVendorKeysAndDoesNotBlackOut() {
        val d = Device(brand="Redmi", model="MiTV_MFFU1", mi="100", extra="30")
        val state = PanelBrightness.read(d::shell)!!
        assertEquals(30, state.percent)
        assertEquals(1, PanelBrightness.set(d::shell, state, 1)?.percent)
        assertEquals("1", d.extra); assertEquals("1", d.mi); assertEquals("128", d.level)
        d.extra = "null"
        d.writes.clear()
        assertNull(PanelBrightness.set(d::shell, state, 60))
        assertTrue(d.writes.isEmpty())
        assertEquals(75, PanelBrightness.set(d::shell, PanelBrightness.read(d::shell)!!, 75)?.percent)
        assertEquals(1, d.writes.size)
    }

    @Test fun neverGuessOrSilentlyAcceptUnsupportedInputs() {
        for (d in listOf(Device(brand="Sony"), Device(brand="TCL"), Device(brand="Coocaa"),
            Device(brand="Xiaomi", model="MiTV-MFTP0", mi="92"), Device(mode="broken"),
            Device(panel="none"), Device(level="2048"), Device(brand="Xiaomi",mi="null"),
            Device(model="OPPOCNM632"), Device(brand="Xiaomi",mi="72",extra="error"))) {
            assertNull(PanelBrightness.read(d::shell)); assertTrue(d.writes.isEmpty())
        }
        val d = Device(); val state = PanelBrightness.read(d::shell)!!
        for (p in listOf(-1,0,101)) assertNull(PanelBrightness.set(d::shell,state,p))
        assertTrue(d.writes.isEmpty())
        d.failWrite = true; assertNull(PanelBrightness.set(d::shell,state,70))
    }

    @Test fun dualKeySilentPartialWriteDoesNotCountAsSuccess() {
        val d = Device(brand="Redmi", model="MiTV_MFFU1", mi="100", extra="60")
        val state = PanelBrightness.read(d::shell)!!
        assertNull(PanelBrightness.set({
            if (it.startsWith("settings put global picture_backlight ")) "" else d.shell(it)
        }, state, 25))
        assertEquals("100",d.mi)
        assertEquals("25",d.extra)
    }

    @Test fun auditedA55UsesLivePanelNotStaleSettingsAndNeverWritesOnDiscovery() {
        val d = Device(brand="Xiaomi", model="MiTV-ASTP0", mode="0", level="102", device="mulan", api="28",
            build="24.7.4.3982", saved="100")
        val asks = mutableListOf<Int?>()
        var actual = 70
        val ctl: (Int?) -> Int? = { asks.add(it); if (it != null) actual = it; actual }
        val s = PanelBrightness.read(d::shell, ctl)!!
        assertEquals(70, s.percent); assertEquals(listOf<Int?>(null), asks)
        assertEquals(45, PanelBrightness.set(d::shell, s, 45, ctl)?.percent)
        assertEquals(listOf(null, 45), asks); assertTrue(d.writes.isEmpty())
        d.mode = "1"; assertNull(PanelBrightness.set(d::shell, s, 65, ctl)); assertEquals(45, actual)
        d.mode = "0"; d.build = "24.7.4.39829"; assertNull(PanelBrightness.read(d::shell, ctl))
        d.build = "24.7.4.3982"; assertNull(PanelBrightness.read(d::shell) { null })
    }

    @Test fun fivePointStepsKeepOneAsTheMinimum() {
        val steps = (0..PanelBrightness.LAST_STEP).map(PanelBrightness::percentAt)
        assertEquals(listOf(1) + (5..100 step 5).toList(), steps)
        steps.forEachIndexed { index, pct -> assertEquals(index, PanelBrightness.stepFor(pct)) }
        assertEquals(0, PanelBrightness.stepFor(0))
        assertEquals(14, PanelBrightness.stepFor(72))
    }

    @Test fun a55RefusesFailedConfirmationWithoutRetryingTheWrite() {
        val d = Device(brand="Xiaomi", model="MiTV-ASTP0", device="mulan", api="28", build="24.7.4.3982", saved="70")
        val asks = mutableListOf<Int?>()
        val ctl: (Int?) -> Int? = { asks.add(it); if (it == null) 70 else null }
        val before = PanelBrightness.read(d::shell, ctl)!!
        assertNull(PanelBrightness.set(d::shell, before, 65, ctl))
        assertEquals(listOf(null, 65), asks)
        d.mode = "1"
        assertNull(PanelBrightness.set(d::shell, before, 55, ctl))
        assertEquals(listOf(null, 65), asks)
        assertTrue(d.writes.isEmpty())
    }

    @Test fun readbackIsRequiredAndReadErrorsAreNotLevels() {
        val d = Device()
        val state = PanelBrightness.read(d::shell)!!
        assertNull(PanelBrightness.set({ if (it == PanelBrightness.PROBE) d.shell(it) else "" }, state, 85))
        assertNull(PanelBrightness.read { "Exception: denied" })
    }
}

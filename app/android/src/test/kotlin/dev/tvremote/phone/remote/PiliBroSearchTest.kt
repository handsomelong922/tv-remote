package dev.tvremote.phone.remote

import org.junit.Assert.*
import org.junit.Test

class PiliBroSearchTest {
    @Test fun sendsEncodedChineseExplicitlyAndDoesNotTouchTheIme() {
        val calls = mutableListOf<String>()
        assertEquals(PiliBroSearch.Result.OPENED, PiliBroSearch.open("中文 & ' +🙂", { true }) {
            calls += it
            if (calls.size == 1) "package:/installed/base.apk" else "Starting: Intent\nStatus: ok\n"
        })
        assertEquals(listOf(
            "pm path org.BroTech.gege.pilibro",
            "am start -W -a android.intent.action.VIEW -d 'bilibili://search/?keyword=%E4%B8%AD%E6%96%87%20%26%20%27%20%2B%F0%9F%99%82' -p org.BroTech.gege.pilibro"
        ), calls)
    }

    @Test fun failedExplicitActionNeverFallsBackToAnotherHandler() {
        val calls = mutableListOf<String>()
        assertEquals(PiliBroSearch.Result.NOT_CONFIRMED, PiliBroSearch.open("你好", { true }) {
            calls += it
            if (it.startsWith("pm path")) "package:installed" else "Error: Activity not started"
        })
        assertEquals(2, calls.size)
    }

    @Test fun noCommandIfInvalidAndNoLaunchAfterDisconnection() {
        assertEquals(PiliBroSearch.Result.INVALID, PiliBroSearch.open("中".repeat(1300), { true }) { error("no ADB") })
        var calls = 0
        assertEquals(PiliBroSearch.Result.CANCELED, PiliBroSearch.open("中文", { calls == 0 }) {
            calls++
            assertTrue(it.startsWith("pm path"))
            "package:installed"
        })
        assertEquals(1, calls)
    }
}

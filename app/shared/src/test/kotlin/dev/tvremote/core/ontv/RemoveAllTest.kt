package dev.tvremote.core.ontv

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** "Remove everything" on a made-up TV: the old home screen is there before TV Home goes, TV Setup goes last, and nothing goes when it is not. */
class RemoveAllTest {
    private class Tv(vararg apps: String) {
        val on = apps.toMutableSet()
        val homes = mutableMapOf(HOME to "$HOME/.HomeActivity", OLD to "$OLD/.Main")
        var role = HOME
        var rec = ""
        val gone = mutableListOf<String>()
        val said = mutableListOf<String>()
        val refuse = mutableSetOf<String>()
        fun sh(raw: String): String {
            val c = raw.replace(TvUser.ID, "0"); said += c
            Regex("pm uninstall ([\\w.]+)").find(c)?.let { val p = it.groupValues[1]; if (p in refuse) return "Failure"; on -= p; gone += p; if (role == p) role = homes.keys.firstOrNull { h -> h in on } ?: "android"; return "Success" }
            Regex("^pm path (\\S+)$").find(c)?.let { return if (it.groupValues[1] in on) "package:/data/app/x.apk" else "" }
            Regex("^pm enable --user 0 (\\S+)$").find(c)?.let { on += it.groupValues[1]; return "" }
            Regex("^cmd package set-home-activity ([\\w.]+)/").find(c)?.let { role = it.groupValues[1]; return "" }
            if (c.startsWith("pm list packages")) return if ("-d" in c) "" else on.joinToString("\n") { "package:$it" }
            if (c == LauncherSwap.RESOLVE_HOME) return homes[role]?.takeIf { role in on } ?: "android/com.android.internal.app.ResolverActivity"
            if (c.startsWith("cmd package query-activities")) return homes.filterKeys { it in on }.values.joinToString("\n")
            if (c.startsWith("cat ${LauncherSwap.REC}")) return rec
            return ""
        }
        var undone = 0
        var stuck = false
        val lines = mutableListOf<String>()
        var leaving = false
        fun run(keep: Set<String> = emptySet(), dns: Boolean = false) = RemoveAll(::sh, "en", { undone++ }, { stuck }, { lines += it }).also { it.pause = { } }.run(keep, dns) { leaving = true; assertFalse(SETUP in gone) }
        fun fails(): String = try { run(); "" } catch (e: IOException) { e.message ?: "" }
    }
    private companion object { const val HOME = "dev.tvremote.home"; const val OLD = "com.google.android.tvlauncher"; const val SETUP = "dev.tvremote.setup"; const val KEYS = "dev.tvremote.setup.keys" }

    @Test fun allOfOursGoesTvSetupLastAndTheOldHomeIsBack() {
        val tv = Tv(HOME, OLD, SETUP, KEYS, "dev.tvremote.channels", "dev.tvremote.games", "dev.tvremote.setup.voice", "dev.tvremote.phone", "com.netflix.ninja")
        tv.run()
        assertEquals(setOf(OLD, "com.netflix.ninja", "dev.tvremote.phone"), tv.on)
        assertEquals(HOME, tv.gone.first()); assertEquals(SETUP, tv.gone.last())
        assertEquals(OLD, tv.role); assertEquals(1, tv.undone); assertTrue(tv.leaving)
    }

    @Test fun anAppThePersonKeepsStays() {
        val tv = Tv(HOME, OLD, SETUP, "dev.tvremote.channels", "dev.tvremote.games")
        tv.run(setOf("dev.tvremote.channels"))
        assertEquals(setOf(OLD, "dev.tvremote.channels"), tv.on)
    }

    @Test fun aHomeTurnedOffByTheSwapComesBackFirst() {
        val tv = Tv(HOME, SETUP)
        tv.rec = JSONObject().put("pkg", HOME).put("comp", "$HOME/.HomeActivity").put("prev", "$OLD/.Main").put("off", org.json.JSONArray(listOf(OLD))).put("state", "kept").toString()
        tv.run()
        assertEquals(OLD, tv.role); assertEquals(setOf(OLD), tv.on)
    }

    @Test fun withNoOtherHomeScreenNothingIsRemoved() {
        val tv = Tv(HOME, SETUP)
        assertEquals("removeall:no_home", tv.fails())
        assertTrue(tv.gone.isEmpty())
    }

    @Test fun appsUndoCouldNotTurnOnKeepEverything() {
        val tv = Tv(HOME, OLD, SETUP).also { it.stuck = true }
        assertEquals("removeall:apps_off", tv.fails())
        assertTrue(tv.gone.isEmpty())
    }

    @Test fun aRefusedUninstallStopsBeforeTvSetup() {
        val tv = Tv(HOME, OLD, SETUP).also { it.refuse += HOME }
        assertTrue(tv.fails().contains("TV Home")); assertTrue(SETUP in tv.on)
    }

    @Test fun dnsGoesBackOnlyWhenAsked() {
        val tv = Tv(OLD, SETUP); tv.run(); assertFalse(tv.said.any { "private_dns_mode opportunistic" in it })
        val b = Tv(OLD, SETUP); b.run(dns = true); assertTrue(b.said.any { "private_dns_mode opportunistic" in it })
    }
}

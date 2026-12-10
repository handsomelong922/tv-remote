package dev.tvremote.core.ontv

import kotlin.math.roundToInt

/** Native TV backlight; never substitute the independent TV Setup colour layer.
 * Device routing informed by pengchujin/aerial-tv, Brightness.kt and devices.json at 2ead210.
 * ADB runs only fixed Settings operations for manual Android panels and some Xiaomi/Redmi sets.
 * One audited A55 firmware uses its own typed MiTV middleware, only when its interfaces answer.
 * Other Xiaomi middleware-only sets, TCL/Hisense/Changhong/Skyworth vendor SDKs, Sony, projectors and
 * external HDMI displays are not supported by these routes. Never fall back to a colour overlay.
 * Reference: https://github.com/pengchujin/aerial-tv/blob/2ead210bafe5423d1b60be864b9da3aa08d6d529/app/src/main/java/app/orchard/tv/system/Brightness.kt
 */
object PanelBrightness {
    private fun get(ns: String, key: String) = "settings ${if (ns == "system") "--user current " else ""}get $ns $key"
    private fun put(ns: String, key: String, v: Int) = "settings ${if (ns == "system") "--user current " else ""}put $ns $key $v"
    internal val PROBE = listOf("getprop ro.product.brand", "getprop ro.product.model", "getprop ro.product.manufacturer",
        get("system","screen_brightness_mode"), get("system","screen_brightness"), get("global","picture_backlight"),
        get("global","xiaomi_picture_backlight"), "getprop ro.product.device", "getprop ro.build.version.sdk",
        "getprop ro.build.display.id", "getprop ro.build.version.incremental", get("system","backLightForNormal"),
        // Read only: don't try to drive a kernel node or an HDMI box's status LED.
        "for f in /sys/class/backlight/*/max_brightness; do if [ -r \"\$f\" ]; then cat \"\$f\"; break; fi; done").joinToString("; ")
    const val LAST_STEP = 20
    fun percentAt(step: Int): Int = if (step <= 0) 1 else step.coerceAtMost(LAST_STEP) * 5
    fun stepFor(percent: Int): Int = (0..LAST_STEP).minByOrNull { kotlin.math.abs(percent.coerceIn(1, 100) - percentAt(it)) } ?: 0
    enum class Route { ANDROID, MI, MI_DUAL, MI_A55 }
    data class State(val route: Route, val percent: Int, internal val legacyPercent: Int? = null)
    private val vendorSdk = listOf("tcl","sony","hisense","vidaa","skyworth","coocaa","changhong","xgimi","jmgo","vimgo","fengmi","formovie","letv","leeco","konka")
    private val ignoreAndroid = setOf("OPPOCNM632","5S09-A3","6S58-K6S","NL5H00X","VIMGO","KONKA ANDROID TV V810")
    private fun scale(raw: Int, max: Int) = (raw * 100.0 / max).roundToInt().coerceIn(0,100)
    private val auditedBuild = Regex("(?<![0-9.])24\\.7\\.4\\.3982(?![0-9.])")
    fun read(sh: (String) -> String): State? = read(sh, null)
    fun read(sh: (String) -> String, native: ((Int?) -> Int?)?): State? {
        val route = inspect(sh) ?: return null
        if (route.route != Route.MI_A55) return route
        return native?.invoke(null)?.takeIf { it in 1..100 }?.let { State(Route.MI_A55, it) }
    }
    // Inspect only identifies the route; the A55 setting is not a hardware-level reading.
    private fun inspect(sh: (String) -> String): State? {
        val lines = sh(PROBE).trimEnd().lines().map { it.trim() }
        if (lines.size !in 12..13) return null
        val model = lines[1].uppercase(java.util.Locale.ROOT).replace('_','-')
        val identity = lines.take(3).joinToString(" ").lowercase(java.util.Locale.ROOT)
        val mode = lines[3]
        if (mode != "0" && mode != "null") return null // Don't fight the automatic/unknown mode.
        val mi = model.startsWith("MITV") || listOf("xiaomi","redmi").any { it in identity }
        if (mi) {
            if (model in setOf("MITV-MFTP0","MITV-MTTP0")) return null // These ignore the Xiaomi setting.
            if (lines[5] == "null" && lines[6] == "null" &&
                model == "MITV-ASTP0" && lines[7].equals("mulan", true) && lines[8] == "28" &&
                (auditedBuild.containsMatchIn(lines[9]) || auditedBuild.containsMatchIn(lines[10])) &&
                lines[11].toIntOrNull()?.let { it in 0..100 } == true) {
                return State(Route.MI_A55, -1)
            }
            val legacy = lines[5].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
            if (lines[6] == "null") return State(Route.MI, legacy)
            val panel = lines[6].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
            return State(Route.MI_DUAL, panel, legacy)
        }
        if (mode != "0" || vendorSdk.any { it in identity } || model in ignoreAndroid) return null
        if (lines.getOrNull(12)?.toIntOrNull()?.let { it > 1 } != true) return null
        val raw = lines[4].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        return State(Route.ANDROID, scale(raw,255))
    }
    /** Called when a drag is committed, not on every pixel. Re-probe first in case automatic mode changed. */
    fun set(sh: (String) -> String, last: State, pct: Int, native: ((Int?) -> Int?)? = null): State? {
        if (pct !in 1..100) return null // Zero on Xiaomi can blank the screen completely.
        val before = inspect(sh)?.takeIf { it.route == last.route } ?: return null
        // The A55 helper's set action reads the live level, guards the relative change and
        // verifies it itself. Do not launch a redundant read-only instance before it.
        if (before.percent == pct && (before.legacyPercent == null || before.legacyPercent == pct)) return before
        val writes = when (before.route) {
            Route.MI_A55 -> return native?.invoke(pct)?.takeIf { it == pct }?.let { State(Route.MI_A55, it) }
            Route.ANDROID -> listOf(put("system","screen_brightness",(pct * 255.0 / 100).roundToInt()))
            Route.MI -> listOf(put("global","picture_backlight",pct))
            Route.MI_DUAL -> listOf(put("global","xiaomi_picture_backlight",pct), put("global","picture_backlight",pct))
        }
        for (cmd in writes) if (sh(cmd).isNotBlank()) return null
        return read(sh)?.takeIf { it.route == before.route && it.percent == pct && (it.legacyPercent == null || it.legacyPercent == pct) }
    }
}

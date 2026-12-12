package dev.tvremote.phone.remote

import android.widget.SeekBar
import android.widget.TextView
import dev.tvremote.core.T
import dev.tvremote.core.ontv.RemoteLabels
import dev.tvremote.core.ontv.PanelBrightness
import dev.tvremote.core.picture.Tv
import dev.tvremote.phone.MainActivity
import dev.tvremote.phone.media.say
import java.util.concurrent.Executors

/** Only the slider inside the colour popup controls the panel. The remote’s inline slider remains the overlay control. */
internal class BrightnessSlider(private val a: MainActivity, private val bar: SeekBar, private val label: TextView) {
    companion object {
        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "tvr-backlight").apply { isDaemon = true } }
    }
    @Volatile private var target: Tv? = null
    @Volatile private var generation = 0L
    private var state: PanelBrightness.State? = null
    private var busy = false
    private var dragging = false
    private var desired: Int? = null
    private val commit = Runnable { write() }
    init {
        bar.max = PanelBrightness.LAST_STEP // 1%, then five-point steps; never extinguish a panel.
        bar.keyProgressIncrement = 1
        bar.contentDescription = T("tvread.set_screen_brightness")
        paint(null)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || state == null) return
                val percent = PanelBrightness.percentAt(progress)
                desired = percent
                label.text = "$percent%"
                if (!dragging) { a.ui.removeCallbacks(commit); a.ui.postDelayed(commit, 100) }
            }
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true; a.ui.removeCallbacks(commit) }
            override fun onStopTrackingTouch(bar: SeekBar) { dragging = false; write() }
        })
        label.setOnClickListener { if (!busy && !dragging) refresh(target, force = true, explain = true) }
    }
    private fun paint(s: PanelBrightness.State?) {
        bar.isEnabled = s != null
        label.text = s?.let { "${it.percent}%" } ?: "—"
        bar.progress = PanelBrightness.stepFor(s?.percent ?: 1)
        label.contentDescription = if (s == null) T("dim.native_unavailable") else bar.contentDescription.toString() + " " + label.text
    }
    fun reset() { refresh(null, force = true) }
    fun refresh(next: Tv?, force: Boolean = false, explain: Boolean = false) {
        if (next === target && !force) return
        target = next
        val mine = ++generation
        desired = null; state = null; dragging = false; busy = next != null
        a.ui.removeCallbacks(commit)
        paint(null)
        if (next == null) return
        io.execute {
            val found = runCatching { PanelBrightness.read({ shell(next, mine, it) }, { panel(next, mine, it) }) }.getOrNull()
            a.ui.post {
                if (!valid(next, mine)) return@post
                busy = false; state = found; paint(found)
                if (found == null && explain) a.say(T("dim.native_unavailable"), true)
            }
        }
    }
    private val helper by lazy { a.assets.open("tvr-helper.jar").use { it.readBytes() } }
    private val helperHash by lazy {
        java.security.MessageDigest.getInstance("SHA-256").digest(helper).joinToString("") { "%02x".format(it) }
    }
    // Used only on the serial I/O worker. Reuse install discovery for this ADB connection;
    // every execution still checks the exact SHA-256 on the TV before using the helper.
    private var cachedPath: Pair<dev.tvremote.core.adb.Adb, String>? = null
    private var cachedGeneration = -1L
    private fun panel(tv: Tv, g: Long, level: Int?): Int? {
        check(valid(tv, g))
        val adb = tv.adb()
        val path = cachedPath?.takeIf { cachedGeneration == g && it.first === adb }?.second
            ?: RemoteLabels.install(adb, helper).also {
                cachedGeneration = g
                cachedPath = adb to it
            }
        val args = if (level == null) "read" else "set " + level.also { require(it in 1..100) }
        // Only factory, read-only framework libraries. The matching ROM supplies its own typed AIDL.
        val cp = "$path:/system/framework/mitvmiddleware.jar:/system/framework/mitvmiddlewareimpl.jar"
        check(valid(tv, g) && tv.adb() === adb)
        val out = adb.shell("if [ \"\$(toybox sha256sum $path | cut -d' ' -f1)\" = \"$helperHash\" ]; then " +
            "CLASSPATH=$cp app_process / dev.tvremote.core.MiPanel $args 2>/dev/null; fi", 3500)
        return out.lineSequence().map { it.trim() }.filter { it.startsWith("TVR_PANEL=") }
            .singleOrNull()?.substringAfter('=')?.toIntOrNull()?.takeIf { it in 1..100 }
            .also { if (it == null) cachedPath = null }
    }
    private fun shell(tv: Tv, g: Long, cmd: String): String {
        check(valid(tv, g))
        return tv.adb().shell(cmd, 3500)
    }
    private fun valid(tv: Tv, g: Long) = generation == g && target === tv && a.tv === tv && tv.ready() && !a.isFinishing
    private fun write() {
        val tv = target ?: return
        val mine = generation
        val from = state ?: return
        val to = desired ?: return
        if (busy || dragging || !valid(tv, mine)) return
        desired = null; busy = true
        io.execute {
            val result = runCatching {
                PanelBrightness.set({ shell(tv, mine, it) }, from, to, { panel(tv, mine, it) })
            }.getOrNull()
            a.ui.post {
                if (!valid(tv, mine)) return@post
                busy = false
                if (result == null) {
                    // A stale percent is not evidence the TV accepted it. Re-read, do not retry the write.
                    a.say(T("now_playing.the_tv_did_not_3"), true); refresh(tv, force = true)
                } else {
                    state = result
                    if (desired == null && !dragging) paint(result) else write()
                }
            }
        }
    }
}

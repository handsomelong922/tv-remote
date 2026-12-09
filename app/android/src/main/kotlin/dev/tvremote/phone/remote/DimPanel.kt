package dev.tvremote.phone.remote

import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import dev.tvremote.core.T
import dev.tvremote.core.ontv.Dim
import dev.tvremote.core.ontv.SetupNeed
import dev.tvremote.core.picture.Tv
import dev.tvremote.phone.MainActivity
import dev.tvremote.phone.media.say
import dev.tvremote.phone.ui.ACCENT
import dev.tvremote.phone.ui.BTN
import dev.tvremote.phone.ui.MUTED
import dev.tvremote.phone.ui.Popup
import dev.tvremote.phone.ui.button
import dev.tvremote.phone.ui.col
import dev.tvremote.phone.ui.dp
import dev.tvremote.phone.ui.gap
import dev.tvremote.phone.ui.icon
import dev.tvremote.phone.ui.label
import dev.tvremote.phone.ui.menu
import dev.tvremote.phone.ui.setLabel
import org.json.JSONObject

private const val DIM_BAR = "forkNativeDimBar"
private const val STEP = 5
private val dimIo = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
    Thread(r, "tvr-dim").apply { isDaemon = true }
}

internal fun MainActivity.dimBar(): View = DimBar(this)
internal fun MainActivity.refreshDimBar() { remote.findViewWithTag<DimBar>(DIM_BAR)?.refresh() }
internal fun MainActivity.openDimPanel() {
    if (!needsAdb()) remote.findViewWithTag<DimBar>(DIM_BAR)?.open()
}

/** One short native row and one popup share the TV's overlay state. No navigation to Manage. */
private class DimBar(private val a: MainActivity) : LinearLayout(a) {
    private data class State(val on: Boolean, val color: String, val pct: Int) {
        fun json() = JSONObject().put("on", on).put("color", color).put("pct", pct)
        companion object {
            fun from(o: JSONObject): State = Dim.clean(o).let { State(it.getBoolean("on"), it.getString("color"), it.getInt("pct")) }
        }
    }
    private data class Controls(val color: Button, val off: Button, val slider: SeekBar, val value: TextView, val status: TextView)

    private var tv: Tv? = null
    private var epoch = 0
    private var loading = false
    private var sending = false
    private var applied: State? = null
    private var pending: State? = null
    private var showing: State? = null
    private var statusText = ""
    private var dialog: Popup? = null
    private var popup: Controls? = null
    private val dispatch = Runnable { send() }
    private val icon = a.icon("@sun", T("rkey.dim"), BTN)
    private val inlineSlider = newSlider()

    init {
        tag = DIM_BAR
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        weightSum = 10f
        addView(icon, LayoutParams(0, a.dp(48), 1f))
        addView(inlineSlider, LayoutParams(0, a.dp(48), 9f))
        icon.setOnClickListener { if (!a.needsAdb()) open() }
        render(null)
    }

    private fun newSlider(): SeekBar = SeekBar(a).apply {
        max = (Dim.MAX_PCT - Dim.MIN_PCT) / STEP
        contentDescription = T("dim.strength")
        setPaddingRelative(a.dp(8), 0, a.dp(9), 0)
        if (Build.VERSION.SDK_INT >= 23) {
            fun line(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = a.dp(3).toFloat() }
            val track = LayerDrawable(arrayOf(line(BTN), ClipDrawable(line(ACCENT), Gravity.START, ClipDrawable.HORIZONTAL)))
            track.setId(0, android.R.id.background)
            track.setId(1, android.R.id.progress)
            for (layer in 0..1) {
                track.setLayerHeight(layer, a.dp(5))
                track.setLayerGravity(layer, Gravity.FILL_HORIZONTAL or Gravity.CENTER_VERTICAL)
            }
            progressDrawable = track
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ACCENT)
                setSize(a.dp(18), a.dp(18))
            }
            thumbOffset = a.dp(9)
        }
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) showing?.let { change(it.copy(on = true, pct = Dim.MIN_PCT + progress * STEP), 120) }
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) { schedule(0) }
        })
    }

    fun open() {
        if (dialog?.isShowing == true) return
        refresh(retry = true)
        val source = tv
        if (source == null) { a.say(T("errors.still_connecting_tv_over"), true); return }
        val mine = epoch
        val color = a.button("", BTN)
        val off = a.button(T("dim.off"), BTN).apply { contentDescription = T("rkey.dim") + ": " + T("dim.off") }
        val slider = newSlider()
        val value = a.label("", 13, MUTED).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val status = a.label("", 13, MUTED)
        val row = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(color, LayoutParams(a.dp(110), a.dp(48)))
        row.addView(slider, LayoutParams(0, a.dp(48), 1f))
        row.addView(value, LayoutParams(a.dp(40), a.dp(48)))
        val body = a.col().apply { setPadding(a.dp(14), 0, a.dp(14), a.dp(8)) }
        body.addView(row)
        body.addView(off, LayoutParams(a.dp(110), -2).apply { topMargin = a.dp(6) })
        body.addView(status, a.gap(4))

        color.setOnClickListener {
            val state = showing ?: return@setOnClickListener
            val colors = Dim.COLORS.keys.toList()
            a.menu(T("remote.colour"), colors.indexOf(state.color), colors.map { c ->
                Triple(T("dim.$c"), "") {
                    if (current(source, mine)) showing?.let { change(it.copy(on = true, color = c), 0) }
                }
            })
        }
        off.setOnClickListener { if (current(source, mine)) showing?.let { change(it.copy(on = false), 0) } }
        popup = Controls(color, off, slider, value, status)
        val d = Popup.Builder(a).setTitle(T("rkey.dim")).setView(body).setNegativeButton(T("common.close"), null)
            .setOnDismissListener { popup = null; dialog = null; schedule(0) }.create()
        dialog = d
        d.setCanceledOnTouchOutside(true)
        render(showing)
        d.show()
    }

    fun refresh(retry: Boolean = false) {
        val next = a.tv?.takeIf { it.ready() && a.basic == null && a.host != null }
        val changed = tv !== next
        if (!changed && (!retry || loading || applied != null || next == null)) return
        if (changed) dialog?.dismiss()
        tv = next
        epoch++
        applied = null; pending = null; sending = false; loading = next != null
        statusText = ""
        a.ui.removeCallbacks(dispatch)
        render(null)
        if (next == null) return
        val mine = epoch
        dimIo.execute {
            if (!current(next, mine)) return@execute
            var error = ""
            val state = try { State.from(Dim.call({ next.adb().shell(it, 3500) }, null)) }
            catch (e: SetupNeed.Missing) { error = T("core.fr_setup_missing"); null }
            catch (e: Exception) { error = T("now_playing.the_tv_did_not_3"); null }
            a.ui.post {
                if (!current(next, mine)) return@post
                loading = false; applied = state; statusText = error
                render(state)
            }
        }
    }

    private fun current(source: Tv, mine: Int) =
        mine == epoch && tv === source && a.tv === source && source.ready() && !a.isFinishing

    private fun change(state: State, wait: Long) {
        if (tv == null || a.tv !== tv) return
        pending = state
        render(state)
        schedule(wait)
    }

    private fun schedule(wait: Long) {
        a.ui.removeCallbacks(dispatch)
        if (pending != null && !sending) a.ui.postDelayed(dispatch, wait)
    }

    private fun send() {
        val source = tv ?: return
        val want = pending ?: return
        val mine = epoch
        if (sending || !current(source, mine)) return
        sending = true; pending = null
        dimIo.execute {
            val confirmed = try {
                if (!current(source, mine)) null else State.from(Dim.call({ source.adb().shell(it, 3500) }, want.json()))
            } catch (e: Exception) { null }
            a.ui.post {
                if (!current(source, mine)) return@post
                sending = false
                if (confirmed != null) applied = confirmed
                if (pending == null) {
                    render(applied)
                    if (confirmed == null) a.say(T("now_playing.the_tv_did_not_3"), true)
                }
                schedule(0)
            }
        }
    }

    private fun render(state: State?) {
        showing = state
        val position = ((state?.pct ?: Dim.PCT) - Dim.MIN_PCT) / STEP
        inlineSlider.isEnabled = state != null
        inlineSlider.progress = position
        popup?.let {
            it.color.setLabel(state?.let { s -> T("dim.${s.color}") + " ▾" } ?: T("remote.colour"))
            it.color.isEnabled = state != null
            it.off.isEnabled = state?.on == true
            it.slider.isEnabled = state != null
            it.slider.progress = position
            it.value.text = state?.let { s -> "${s.pct}%" }.orEmpty()
            it.status.text = statusText
            it.status.visibility = if (statusText.isEmpty()) GONE else VISIBLE
        }
    }
}

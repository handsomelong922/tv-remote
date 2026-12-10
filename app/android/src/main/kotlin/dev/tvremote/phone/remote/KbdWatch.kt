package dev.tvremote.phone.remote

import dev.tvremote.phone.MainActivity

import android.view.View
import dev.tvremote.core.adb.TvKeyboard
import dev.tvremote.core.adb.TvKeyboard.Do
import dev.tvremote.core.picture.Tv
import java.util.concurrent.Executors

/**
 * Opens the typing box by itself when the TV's own keyboard comes up (someone focused a search box there), as the page does
 * (js/remote.js, kbdFollow). Needs the ADB session (`tv`): the TV's input method is read through it about once a second, only
 * while the remote is on screen. Turned off in About (pref "kbdAuto", on by default).
 */
internal class KbdWatch(private val a: MainActivity) {
    private class Session(val tv: Tv) {
        val follow = TvKeyboard.Follow()
        val reader = TvKeyboard.Reader(includeFocused = false)
    }
    private var session: Session? = null
    private val work = Executors.newSingleThreadExecutor()
    private var asking = false

    fun closedByPerson() { session?.follow?.closedByPerson() }
    fun typedByPerson() { session?.follow?.typedByPerson() }
    fun reset() { session = null }                                    // a resumed or different TV starts with a baseline, not an open event
    fun close() { reset(); a.ui.removeCallbacks(tick); work.shutdownNow() }

    private fun activeTv(): Tv? = a.tv?.takeIf {
        a.foreground && a.remote.visibility == View.VISIBLE && !a.covered() && a.prefs.getBoolean("kbdAuto", true) && it.ready()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (work.isShutdown) return
            a.ui.postDelayed(this, 1000)
            val tv = activeTv() ?: run { reset(); return }
            val here = session?.takeIf { it.tv === tv } ?: Session(tv).also { session = it }
            if (asking) return
            asking = true
            work.execute {
                val shown = try { here.reader.ask { tv.shell(it) } } catch (e: Exception) { null }
                a.ui.post {
                    asking = false
                    if (session !== here) return@post
                    if (activeTv() !== tv) { reset(); return@post }
                    if (shown == null) return@post
                    when (here.follow.read(shown)) {
                        Do.OPEN -> a.kbdOpen(true)
                        Do.CLOSE -> a.kbdOpen(false)
                        Do.NONE -> {}
                    }
                }
            }
        }
    }

    fun start() { a.ui.removeCallbacks(tick); a.ui.post(tick) }
}

package dev.tvremote.phone.remote

import android.os.Handler
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Reuses the same generic ADB editor. Provisional Pinyin is never sent; rapid edits coalesce. */
internal class GuardedLiveUi(
    private val ui: Handler,
    private val field: EditText,
    private val toggle: Switch,
    private val status: TextView,
    private val currentOnMain: () -> Boolean,
    private val currentOnWire: () -> Boolean,
    private val shell: (String) -> String,
    private val label: (String, String) -> String
) {
    private val work = Executors.newSingleThreadExecutor()
    private val active = AtomicBoolean(false)
    private var busy = false
    private var last = ""
    private val sync = GuardedLiveClient(shell, {
        android.util.Base64.encodeToString(it, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
    })

    private val tick = object : Runnable {
        override fun run() {
            if (!active.get()) return
            if (!currentOnMain()) {
                stop(label("电视连接已变更，实时输入已停止。", "The TV connection changed; live input stopped."))
                return
            }
            // A composing span can end without an onTextChanged callback on some phone IMEs.
            if (!busy) field.text.committedForTv()?.let { draft ->
                val desired = phoneTypingText(draft, last)
                if (desired != last) {
                    busy = true
                    work.execute {
                        val result = sync.update(desired) { active.get() && currentOnWire() }
                        ui.post {
                            busy = false
                            if (!active.get()) return@post
                            when (result) {
                                GuardedLiveClient.Result.APPLIED, GuardedLiveClient.Result.UNCHANGED -> last = desired
                                GuardedLiveClient.Result.INPUT_TOO_LONG ->
                                    stop(label("这段文字超出实时输入大小限制，已保留手机草稿。", "Live text is too long. The phone draft was kept."))
                                GuardedLiveClient.Result.NOT_READY ->
                                    stop(label("当前输入框无法验证文字或光标，已停止同步。草稿已保留。",
                                        "The current editor cannot be verified. Live input stopped; the draft was kept."))
                                GuardedLiveClient.Result.UNCERTAIN ->
                                    stop(label("无法确认电视上的文字，已停止同步。请先看电视，不要重复发送。",
                                        "Could not verify TV text. Live input stopped; check the TV before resending."))
                                GuardedLiveClient.Result.CANCELED -> stop()
                            }
                        }
                    }
                }
            }
            ui.postDelayed(this, 100)
        }
    }

    fun start() {
        active.set(true)
        status.text = label("实时输入：拼音选字后才发送。", "Live input sends committed text only.")
        ui.post(tick)
    }

    fun stop(reason: String? = null) {
        active.set(false)
        ui.removeCallbacks(tick)
        work.shutdown()
        if (reason != null) {
            toggle.setOnCheckedChangeListener(null)
            toggle.isChecked = false
            toggle.isEnabled = false
            status.text = reason
        }
    }
}

package dev.tvremote.phone.remote

import android.app.AlertDialog
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import dev.tvremote.core.Words
import dev.tvremote.phone.MainActivity
import dev.tvremote.phone.media.say
import java.util.concurrent.atomic.AtomicBoolean

/** Kept in a separate dialog so the old live/clipboard path never sees this text. */
internal fun MainActivity.showAdbImeDialog() {
    fun label(zh: String, en: String) = if (Words.lang.startsWith("zh")) zh else en
    val target = tv?.takeIf { it.ready() } ?: run {
        say(label("请先用 ADB 连接电视。", "Connect to the TV over ADB first."), true); return
    }
    val link = target.link() ?: run {
        say(label("请先用 ADB 连接电视。", "Connect to the TV over ADB first."), true); return
    }
    val field = EditText(this).apply {
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        hint = label("输入要发送的文字", "Text to send")
    }
    val realtime = Switch(this).apply { text = label("实时输入（测试）", "Live input (test)") }
    val feedback = TextView(this)
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(field, LinearLayout.LayoutParams(-1, -2))
        addView(realtime, LinearLayout.LayoutParams(-1, -2))
        addView(feedback, LinearLayout.LayoutParams(-1, -2))
    }
    val heading = label("ADB 文字发送（测试）", "ADB text (test)")
    val dialog = AlertDialog.Builder(this)
        .setTitle(heading)
        .setMessage(label("在电视上选用 TV Remote 输入，并打开目标搜索框。发送不会自动搜索。",
            "Select TV Remote Input on the TV and open its search field. Send does not submit the search."))
        .setView(content)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(label("发送", "Send"), null)
        .create()
    val open = AtomicBoolean(true)
    var liveUi: GuardedLiveUi? = null
    dialog.setOnDismissListener { open.set(false); liveUi?.stop() }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dialog.show()
    field.requestFocus()
    val send = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
    val deviceCurrent = AtomicBoolean(true)
    var uncertainDraft: String? = null
    realtime.setOnCheckedChangeListener { _, enabled ->
        if (!enabled) {
            liveUi?.stop(label("实时输入已停止。草稿已保留；请先查看电视，避免重复发送。",
                "Live input stopped. The draft was kept; check the TV before resending."))
        } else if (!send.isEnabled || field.text.isNotEmpty() || uncertainDraft != null) {
            realtime.isChecked = false
            feedback.text = label("请在输入前开启实时，避免重复发送已有文字。",
                "Turn live input on before typing to avoid sending existing text twice.")
        } else {
            send.isEnabled = false
            liveUi = GuardedLiveUi(ui, field, realtime, feedback,
                { open.get() && foreground && tv === target && target.link() === link && !target.stopped() },
                { open.get() && tv === target && target.link() === link && !target.stopped() },
                { link.shell(it, 3500) }, ::label).also { it.start() }
        }
    }
    send.setOnClickListener {
        val draft = field.text.committedForTv() ?: return@setOnClickListener
        if (draft.isBlank()) return@setOnClickListener
        if (draft == uncertainDraft) {
            say(label("请先看电视输入框，避免重复发送。", "Check the TV first to avoid sending this text twice."), true)
            return@setOnClickListener
        }
        if (!foreground || tv !== target || target.link() !== link) {
            say(label("电视连接已变更，文字没有发送。", "The TV connection changed; text was not sent."), true)
            return@setOnClickListener
        }
        send.isEnabled = false
        val check = object : Runnable {
            override fun run() {
                if (!open.get() || !foreground || tv !== target || target.link() !== link) deviceCurrent.set(false)
                if (deviceCurrent.get() && !send.isEnabled) ui.postDelayed(this, 50)
            }
        }
        deviceCurrent.set(true)
        check.run()
        Thread {
            val result = AdbImeManual.send(phoneTypingText(draft),
                { android.util.Base64.encodeToString(it, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP) },
                { open.get() && deviceCurrent.get() && !target.stopped() && target.link() === link },
                { link.shell(it, 4000) })
            ui.post {
                ui.removeCallbacks(check)
                if (!open.get() || isFinishing) return@post
                send.isEnabled = true
                when (result) {
                    AdbImeManual.Result.CONFIRMED -> if (field.text.toString() == draft) field.setText("")
                    AdbImeManual.Result.IME_NOT_SELECTED -> say(label("电视当前未选用 TV Remote Input；文字未发送。",
                        "TV Remote Input is not selected on the TV; no text was sent."), true)
                    AdbImeManual.Result.NO_FIELD -> say(label("电视未提供可用的普通文字输入框；文字未发送。",
                        "The TV did not provide a usable text field; no text was sent."), true)
                    AdbImeManual.Result.NO_SELECTION -> say(label("电视应用未提供光标位置；文字未发送。",
                        "The TV app did not provide its cursor position; no text was sent."), true)
                    AdbImeManual.Result.STALE_FIELD -> say(label("电视输入框已变更；文字未发送。",
                        "The TV input field changed; no text was sent."), true)
                    AdbImeManual.Result.LINK_FAILURE -> say(label("没收到电视输入组件的应答；文字未发送。",
                        "No usable response from the TV input method; no text was sent."), true)
                    AdbImeManual.Result.READY -> Unit
                    AdbImeManual.Result.INVALID -> say(label("文字太长或包含不支持的字符。", "The text is too long or contains unsupported characters."), true)
                    AdbImeManual.Result.UNCERTAIN -> {
                        uncertainDraft = draft
                        say(label("无法确认是否送达。请先检查电视，文字已保留。",
                            "Delivery could not be confirmed. Check the TV; your text was kept."), true)
                    }
                    AdbImeManual.Result.CANCELED -> Unit
                }
            }
        }.apply { isDaemon = true }.start()
    }
    field.setOnEditorActionListener { _, _, _ -> if (send.isEnabled) send.performClick(); true }
}

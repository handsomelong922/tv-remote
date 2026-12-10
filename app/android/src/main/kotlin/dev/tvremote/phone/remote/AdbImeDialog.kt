package dev.tvremote.phone.remote

import android.app.AlertDialog
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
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
    val heading = label("ADB 文字发送（测试）", "ADB text (test)")
    val dialog = AlertDialog.Builder(this)
        .setTitle(heading)
        .setMessage(label("在电视上选用 TV Remote 输入，并打开目标搜索框。发送不会自动搜索。",
            "Select TV Remote Input on the TV and open its search field. Send does not submit the search."))
        .setView(field)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(label("发送", "Send"), null)
        .create()
    val open = AtomicBoolean(true)
    dialog.setOnDismissListener { open.set(false) }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dialog.show()
    field.requestFocus()
    val send = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
    val deviceCurrent = AtomicBoolean(true)
    var uncertainDraft: String? = null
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
                    AdbImeManual.Result.NO_FIELD -> say(label("未找到可输入的电视搜索框，文字已保留。",
                        "No usable TV input field. Your text was kept."), true)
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

package dev.tvremote.phone.remote

import android.app.AlertDialog
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Button
import android.widget.LinearLayout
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
    val pili = Button(this).apply {
        text = label("在 PiliBro 搜索（直接搜索）", "Search in PiliBro")
    }
    val controls = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(field, LinearLayout.LayoutParams(-1, -2))
        addView(pili, LinearLayout.LayoutParams(-1, -2))
    }
    val heading = label("ADB 文字发送（测试）", "ADB text (test)")
    val dialog = AlertDialog.Builder(this)
        .setTitle(heading)
        .setMessage(label("在电视上选用 TV Remote 输入，并打开目标搜索框。发送不会自动搜索。",
            "Standard Send needs TV Remote Input on the TV. Searching in PiliBro works without switching keyboards."))
        .setView(controls)
        .setNegativeButton(android.R.string.cancel, null)
        .setNeutralButton(label("检查连接", "Check connection"), null)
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
    val checkButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
    checkButton.setOnClickListener {
        if (!foreground || tv !== target || target.link() !== link || !send.isEnabled) return@setOnClickListener
        checkButton.isEnabled = false
        send.isEnabled = false
        Thread {
            val state = AdbImeManual.check { link.shell(it, 3500) }
            ui.post {
                if (!open.get() || isFinishing) return@post
                checkButton.isEnabled = true
                send.isEnabled = true
                if (!foreground || tv !== target || target.link() !== link) return@post
                val status = when (state) {
                    AdbImeManual.Result.READY -> label("电视当前提供了普通输入框。", "The TV reported an eligible input field.")
                    AdbImeManual.Result.IME_NOT_SELECTED -> label("电视当前未选用 TV Remote Input。", "TV Remote Input is not selected on the TV.")
                    AdbImeManual.Result.NO_FIELD -> label("电视已选用输入组件，但没有提供可用输入框。", "The input method is selected, but the TV provided no eligible field.")
                    else -> label("电视输入组件未应答，请检查 ADB 连接。", "No response from TV Remote Input; check the ADB connection.")
                }
                say(status, state != AdbImeManual.Result.READY)
            }
        }.apply { isDaemon = true }.start()
    }
    pili.setOnClickListener {
        if (!send.isEnabled || !foreground || tv !== target || target.link() !== link) return@setOnClickListener
        val draft = field.text.committedForTv() ?: return@setOnClickListener
        if (draft.isBlank()) return@setOnClickListener
        send.isEnabled = false
        pili.isEnabled = false
        Thread {
            val state = PiliBroSearch.open(draft,
                { open.get() && tv === target && target.link() === link && !target.stopped() },
                { link.shell(it, 5000) })
            ui.post {
                if (!open.get() || isFinishing) return@post
                send.isEnabled = true
                pili.isEnabled = true
                when (state) {
                    PiliBroSearch.Result.OPENED -> say(label("已打开 PiliBro 搜索，请看电视结果。", "PiliBro search opened; check the TV results."), false)
                    PiliBroSearch.Result.NOT_INSTALLED -> say(label("未检测到支持的 PiliBro。", "No supported PiliBro installation was found."), true)
                    PiliBroSearch.Result.INVALID -> say(label("请缩短搜索关键词。", "Shorten the search term."), true)
                    PiliBroSearch.Result.NOT_CONFIRMED -> say(label("未确认 PiliBro 已打开搜索。", "Could not confirm PiliBro opened search."), true)
                    PiliBroSearch.Result.CANCELED -> Unit
                }
            }
        }.apply { isDaemon = true }.start()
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
                    AdbImeManual.Result.IME_NOT_SELECTED -> say(label("电视已切换输入法。请重新选择 TV Remote Input；文字未发送。",
                        "The TV switched keyboards. Select TV Remote Input again; no text was sent."), true)
                    AdbImeManual.Result.NO_FIELD -> say(label("电视未提供可用的普通文字输入框；文字未发送。",
                        "The TV did not provide a usable text field; no text was sent."), true)
                    AdbImeManual.Result.NO_SELECTION -> say(label("电视应用未提供光标位置；文字未发送。",
                        "The TV app did not provide the cursor position; no text was sent."), true)
                    AdbImeManual.Result.STALE_FIELD -> say(label("电视输入框已变更；文字未发送。",
                        "The TV input field changed; no text was sent."), true)
                    AdbImeManual.Result.LINK_FAILURE -> say(label("没收到电视输入组件的应答；文字未发送。",
                        "No usable response from TV Remote Input; no text was sent."), true)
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

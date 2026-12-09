package dev.tvremote.phone.remote

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.LinearLayout
import dev.tvremote.core.T
import dev.tvremote.core.Words
import dev.tvremote.i18n.Langs
import dev.tvremote.phone.MainActivity
import dev.tvremote.phone.R
import dev.tvremote.phone.ui.BTN
import dev.tvremote.phone.ui.IconButton
import dev.tvremote.phone.ui.Popup
import dev.tvremote.phone.ui.cell
import dev.tvremote.phone.ui.col
import dev.tvremote.phone.ui.dp
import dev.tvremote.phone.ui.gap
import dev.tvremote.phone.ui.head
import dev.tvremote.phone.ui.icon
import dev.tvremote.phone.ui.row
import dev.tvremote.phone.ui.setOn

private const val SHORTCUT_PREF = "forkRemoteShortcuts"
private const val MEDIA_PREF = "forkMediaExpanded"

private fun MainActivity.shortcutWords(): Context =
    createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Langs.locale(Words.lang)) })

/** Uses the same remote.json entries, capability checks, and original button actions as the stock phone remote. */
internal fun MainActivity.quickPanel(
    topRow: LinearLayout, power: IconButton, mic: IconButton, keyboard: IconButton, toggle: IconButton
) {
    val spec = remoteSpec()
    val builtIn = linkedMapOf("power" to ("power" to power), "voice" to ("mic" to mic), "keyboard" to ("keyboard" to keyboard))
    val extra = (spec.rows["more"].orEmpty().flatten() + spec.menus["tools"].orEmpty().filter { it.id == "dim" })
        .filter { it.id !in builtIn }.distinctBy { it.id }
    val icons = builtIn.mapValues { it.value.first } + extra.associate { it.id to it.icon }
    val buttons = builtIn.mapValues { it.value.second } + extra.associate { it.id to remoteKey(it, 16) }
    val words = shortcutWords()
    val topIds = builtIn.keys.toList()
    val moreIds = extra.map { it.id }
    var state = ShortcutLayout.read(pref(SHORTCUT_PREF), topIds, moreIds)

    fun redrawTop() {
        topRow.removeAllViews()
        state.top.forEachIndexed { i, id -> topRow.addView(buttons.getValue(id), cell(58, i > 0)) }
        topRow.addView(toggle, cell(58, state.top.isNotEmpty()))
        captioned(topRow)
        toggle.caption = T("remote.more")
        greyRows()
    }

    fun title(id: String) = buttons.getValue(id).contentDescription.toString()

    fun editor() {
        val body = col().apply { setPadding(dp(14), 0, dp(14), dp(4)) }
        fun draw() {
            body.removeAllViews()
            for ((section, labelId) in listOf(
                ShortcutSlot.TOP to R.string.fork_shortcuts_top,
                ShortcutSlot.MORE to R.string.fork_shortcuts_more,
                ShortcutSlot.HIDDEN to R.string.fork_shortcuts_hidden
            )) {
                val ids = state.items(section)
                if (ids.isEmpty()) continue
                body.addView(head(words.getString(labelId)), gap(10))
                ids.forEachIndexed { i, id ->
                    body.addView(row("@${icons.getValue(id)}|${title(id)}") {
                        val options = col().apply { setPadding(dp(14), 0, dp(14), dp(4)) }
                        val choice = Popup.Builder(this).setTitle(title(id)).setView(options)
                            .setNegativeButton(T("common.cancel"), null).create()
                        fun operation(label: String, change: () -> ShortcutLayout) {
                            options.addView(row(label) {
                                choice.dismiss()
                                state = change()
                                prefs.edit().putString(SHORTCUT_PREF, state.encode()).apply()
                                redrawTop()
                                draw()
                            })
                        }
                        if (i > 0) operation(words.getString(R.string.fork_shortcuts_up)) { state.shift(id, -1) }
                        if (i < ids.lastIndex) operation(words.getString(R.string.fork_shortcuts_down)) { state.shift(id, 1) }
                        if (section != ShortcutSlot.TOP) {
                            if (state.top.size < ShortcutLayout.TOP_LIMIT) {
                                operation(words.getString(R.string.fork_shortcuts_pin)) { state.place(id, ShortcutSlot.TOP) }
                            } else {
                                for (pinned in state.top) {
                                    operation(words.getString(R.string.fork_shortcuts_swap, title(pinned))) { state.swap(id, pinned) }
                                }
                            }
                        }
                        if (section != ShortcutSlot.MORE) operation(words.getString(R.string.fork_shortcuts_to_more)) { state.place(id, ShortcutSlot.MORE) }
                        if (section != ShortcutSlot.HIDDEN) operation(words.getString(R.string.fork_shortcuts_hide)) { state.place(id, ShortcutSlot.HIDDEN) }
                        choice.setCanceledOnTouchOutside(true)
                        choice.show()
                    }, gap(5))
                }
            }
        }
        draw()
        Popup.Builder(this).setTitle(words.getString(R.string.fork_shortcuts_edit))
            .setMessage(words.getString(R.string.fork_shortcuts_hint)).setView(body)
            .setNeutralButton(words.getString(R.string.fork_shortcuts_reset)) { _, _ ->
                prefs.edit().remove(SHORTCUT_PREF).apply()
                state = ShortcutLayout.read("", topIds, moreIds)
                redrawTop()
            }.setNegativeButton(T("common.close"), null).show()
    }

    toggle.setOnClickListener {
        val body = col().apply { setPadding(dp(14), 0, dp(14), dp(4)) }
        val popup = Popup.Builder(this).setTitle(T("remote.more")).setView(body)
            .setNegativeButton(T("common.close"), null)
            .setPositiveButton(words.getString(R.string.fork_shortcuts_edit)) { _, _ -> ui.post { editor() } }
            .setOnDismissListener { toggle.setOn(false, 16) }.create()
        greyRows()
        val rows = listOf(state.top).filter { it.isNotEmpty() } + state.more.chunked(4)
        rows.forEach { ids ->
            val line = LinearLayout(this).apply { weightSum = 4f }
            for ((i, id) in ids.withIndex()) {
                val original = buttons.getValue(id)
                val button = icon("@${icons.getValue(id)}", title(id), BTN)
                button.alpha = original.alpha
                button.setOnClickListener {
                    popup.dismiss()
                    ui.post { if (!isFinishing && host != null) original.performClick() }
                }
                if (id == "voice") button.setOnLongClickListener {
                    popup.dismiss()
                    ui.post { if (!isFinishing && host != null) original.performLongClick() }
                    true
                }
                line.addView(button, cell(58, i > 0))
            }
            body.addView(captioned(line), gap(8))
        }
        popup.setCanceledOnTouchOutside(true)
        toggle.setOn(true, 16)
        popup.show()
        popup.window?.setDimAmount(0.13f)
    }
    redrawTop()
}

/** The media/volume/channel block stays under the touchpad, and only opens when asked. */
internal fun MainActivity.foldedMedia(controls: LinearLayout, cluster: View) {
    val words = shortcutWords()
    fun show(open: Boolean, button: IconButton) {
        cluster.visibility = if (open) View.VISIBLE else View.GONE
        val label = words.getString(if (open) R.string.fork_shortcuts_less_media else R.string.fork_shortcuts_more_media)
        button.setIcon(if (open) "@up" else "@down", button.currentTextColor)
        button.contentDescription = label
        button.caption = label
        button.setOn(open, 16)
    }
    val button = icon("@down", "", BTN)
    show(prefs.getBoolean(MEDIA_PREF, false), button)
    button.setOnClickListener {
        val open = cluster.visibility != View.VISIBLE
        show(open, button)
        prefs.edit().putBoolean(MEDIA_PREF, open).apply()
    }
    controls.addView(button, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
    controls.addView(cluster, gap(8))
}

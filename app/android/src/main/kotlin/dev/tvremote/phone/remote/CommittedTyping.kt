package dev.tvremote.phone.remote

import android.text.Editable
import android.text.NoCopySpan
import android.text.SpanWatcher
import android.text.Spannable
import android.text.Spanned
import android.text.TextWatcher
import android.view.inputmethod.BaseInputConnection
import dev.tvremote.phone.MainActivity

internal fun Editable.committedForTv(): String? = committedImeText(
    this, BaseInputConnection.getComposingSpanStart(this), BaseInputConnection.getComposingSpanEnd(this)
)

/** Android may finish a composition by removing spans without changing the underlying string. Observe both. */
internal fun MainActivity.watchCommittedTyping() {
    val box = textBox
    val sendCommitted = Runnable {
        if (!quiet && !isFinishing) box.text.committedForTv()?.let { typedLive(it) }
    }
    fun schedule() {
        box.removeCallbacks(sendCommitted)
        // Pinyin IMEs can add the composing marker after replacing chars in the same edit.
        if (!quiet) box.post(sendCommitted)
    }
    val spans = object : SpanWatcher, NoCopySpan {
        override fun onSpanAdded(text: Spannable, what: Any, start: Int, end: Int) {
            if (what !== this && (text.getSpanFlags(what) and Spanned.SPAN_COMPOSING) != 0) schedule()
        }
        override fun onSpanChanged(text: Spannable, what: Any, oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int) {
            if (what !== this && (text.getSpanFlags(what) and Spanned.SPAN_COMPOSING) != 0) schedule()
        }
        override fun onSpanRemoved(text: Spannable, what: Any, start: Int, end: Int) {
            // The flag is no longer available for a removed composing span.
            if (what !== this) schedule()
        }
    }
    fun attach(s: Editable) {
        if (s.getSpanStart(spans) < 0) s.setSpan(spans, 0, s.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
    attach(box.text)
    box.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            if (s == null) return
            attach(s)
            if (!quiet && s.isNotEmpty()) kbdWatch.typedByPerson()
            schedule()
        }
    })
}

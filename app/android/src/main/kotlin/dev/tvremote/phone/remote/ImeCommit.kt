package dev.tvremote.phone.remote

/** Null means the IME still owns provisional text. An empty committed edit is a real deletion. */
internal fun committedImeText(text: CharSequence, composingStart: Int, composingEnd: Int): String? =
    if (composingStart >= 0 && composingEnd > composingStart) null else text.toString()

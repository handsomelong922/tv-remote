package dev.tvremote.phone.remote

/** Convert punctuation entered on the phone, not the letters or the text already in a mirrored TV field. */
internal fun phoneTypingText(text: String, previous: String = ""): String {
    val first = text.commonPrefixWith(previous).length
    val tail = text.substring(first).commonSuffixWith(previous.substring(first)).length
    return buildString(text.length) {
        append(text, 0, first)
        for (i in first until text.length - tail) {
            when (val c = text[i]) {
                in '！'..'／', in '：'..'＠', in '［'..'｀', in '｛'..'～' -> append(c - 0xfee0)
                '。' -> append('.')
                '、' -> append(',')
                '“', '”', '「', '」', '〝', '〞' -> append('"')
                '‘', '’', '『', '』' -> append('\'')
                '【', '〔', '〖' -> append('[')
                '】', '〕', '〗' -> append(']')
                '《', '〈' -> append('<')
                '》', '〉' -> append('>')
                '—', '–' -> append('-')
                '…' -> append("...")
                '·' -> append('.')
                '\u3000' -> append(' ')
                else -> append(c)
            }
        }
        append(text, text.length - tail, text.length)
    }
}

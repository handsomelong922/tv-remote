package dev.tvremote.phone.remote

/** Pure command codec for the opt-in, manual-only TV input method. No clipboard, Enter, or replay. */
internal object AdbImeManual {
    enum class Result { CONFIRMED, NO_FIELD, INVALID, UNCERTAIN, CANCELED }
    private val field = Regex("""field:([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})""")
    private val response = Regex("""^Broadcast completed: result=-?\d+, data="([a-z0-9_:\-]+)"\s*$""")
    private val safe64 = Regex("[A-Za-z0-9_-]{1,5462}={0,2}")
    private const val command = "am broadcast -n dev.tvremote.adbime/.ShellCommand -a dev.tvremote.adbime.SHELL_COMMAND --es op "

    fun send(
        text: String, encode: (ByteArray) -> String,
        current: () -> Boolean, shell: (String) -> String
    ): Result {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > 4096 || text.any { Character.isISOControl(it) }) return Result.INVALID
        val body = encode(bytes)
        if (body.length > 5464 || !safe64.matches(body)) return Result.INVALID
        if (!current()) return Result.CANCELED
        fun status(arg: String) = shell(command + arg).lineSequence()
            .mapNotNull { response.matchEntire(it)?.groupValues?.get(1) }.singleOrNull()
        var attempted = false
        return try {
            val token = status("probe")?.let(field::matchEntire)?.groupValues?.get(1) ?: return Result.NO_FIELD
            if (!current()) return Result.CANCELED
            attempted = true
            when (status("commit --es field $token --es body $body")) {
                "submitted" -> if (current() && status("verify --es field $token") == "confirmed") Result.CONFIRMED else Result.UNCERTAIN
                "no_selection", "no_field", "stale_field" -> Result.NO_FIELD
                "invalid_text" -> Result.INVALID
                else -> Result.UNCERTAIN
            }
        } catch (_: Exception) {
            if (attempted) Result.UNCERTAIN else Result.NO_FIELD
        }
    }
}

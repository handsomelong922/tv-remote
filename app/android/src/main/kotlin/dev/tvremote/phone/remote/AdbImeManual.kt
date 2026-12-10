package dev.tvremote.phone.remote

/** Pure command codec for the opt-in, manual-only TV input method. No clipboard, Enter, or replay. */
internal object AdbImeManual {
    enum class Result {
        CONFIRMED, READY, IME_NOT_SELECTED, NO_FIELD, NO_SELECTION, STALE_FIELD, LINK_FAILURE,
        INVALID, UNCERTAIN, CANCELED
    }
    private val field = Regex("""field:([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})""")
    private val response = Regex("""^Broadcast completed: result=-?\d+, data="([a-z0-9_:\-]+)"\s*$""")
    private val safe64 = Regex("[A-Za-z0-9_-]{1,5462}={0,2}")
    private const val command = "am broadcast -n dev.tvremote.adbime/.ShellCommand -a dev.tvremote.adbime.SHELL_COMMAND --es op "

    private fun status(shell: (String) -> String, arg: String) = shell(command + arg).lineSequence()
        .mapNotNull { response.matchEntire(it)?.groupValues?.get(1) }.singleOrNull()

    private fun missingOrSwitched(shell: (String) -> String, knownNoField: Boolean): Result {
        val id = shell("settings get secure default_input_method").trim()
        return when {
            id == "dev.tvremote.adbime/.BridgeIme" || id == "dev.tvremote.adbime/dev.tvremote.adbime.BridgeIme" ->
                if (knownNoField) Result.NO_FIELD else Result.LINK_FAILURE
            id.matches(Regex("[A-Za-z0-9_.]+/[A-Za-z0-9_.]+")) -> Result.IME_NOT_SELECTED
            else -> Result.LINK_FAILURE
        }
    }

    /** Does not write, read field contents, or change the active keyboard. */
    fun check(shell: (String) -> String): Result = try {
        val observed = status(shell, "probe")
        if (observed != null && field.matches(observed)) Result.READY
        else missingOrSwitched(shell, observed == "no_field")
    } catch (_: Exception) {
        Result.LINK_FAILURE
    }

    fun send(
        text: String, encode: (ByteArray) -> String,
        current: () -> Boolean, shell: (String) -> String
    ): Result {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > 4096 || text.any { Character.isISOControl(it) }) return Result.INVALID
        val body = encode(bytes)
        if (body.length > 5464 || !safe64.matches(body)) return Result.INVALID
        if (!current()) return Result.CANCELED
        var attempted = false
        return try {
            val observed = status(shell, "probe")
            if (!current()) return Result.CANCELED
            val token = observed?.let(field::matchEntire)?.groupValues?.get(1)
                ?: return missingOrSwitched(shell, observed == "no_field")
            attempted = true
            when (status(shell, "commit --es field $token --es body $body")) {
                "submitted" -> if (current() && status(shell, "verify --es field $token") == "confirmed") Result.CONFIRMED else Result.UNCERTAIN
                "no_selection" -> Result.NO_SELECTION
                "no_field", "stale_field" -> Result.STALE_FIELD
                "invalid_text" -> Result.INVALID
                else -> Result.UNCERTAIN
            }
        } catch (_: Exception) {
            if (attempted) Result.UNCERTAIN else Result.LINK_FAILURE
        }
    }
}

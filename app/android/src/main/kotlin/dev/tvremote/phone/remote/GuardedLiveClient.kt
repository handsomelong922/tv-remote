package dev.tvremote.phone.remote

/** Serial, per-editor client. Implementations supply already-authorized commands, not app-specific routes. */
internal class GuardedLiveClient(
    private val shell: (String) -> String,
    private val encode: (ByteArray) -> String,
    private val waitForReceipt: (Long) -> Unit = { Thread.sleep(it) }
) {
    enum class Result { APPLIED, UNCHANGED, NOT_READY, UNCERTAIN, INPUT_TOO_LONG, CANCELED }

    private var token: String? = null
    private var sequence = 0
    private var accepted = ""
    private var stopped = false
    private val session = Regex("""session:([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})""")
    private val response = Regex("""^Broadcast completed: result=-?\d+, data="([a-z0-9_:\-]+)"\s*$""")
    private val safe64 = Regex("[A-Za-z0-9_-]{1,5462}={0,2}")
    private val route = "am broadcast -n dev.tvremote.adbime/.ShellCommand -a dev.tvremote.adbime.SHELL_COMMAND --es op "

    /** Called by one worker only. Once uncertainty exists the same draft is never dispatched again. */
    fun update(desired: String, current: () -> Boolean): Result {
        if (!current()) return Result.CANCELED
        if (stopped) return Result.UNCERTAIN
        if (encodeDraft(desired) == null) return Result.INPUT_TOO_LONG
        if (desired == accepted) return Result.UNCHANGED
        var active = token
        if (active == null) {
            val started = request("live_begin") ?: return Result.NOT_READY
            active = session.matchEntire(started)?.groupValues?.get(1) ?: return Result.NOT_READY
            token = active
        }
        if (!desired.startsWith(accepted) && !accepted.startsWith(desired)) {
            // Replace the changed suffix via two separately read-confirmed operations. No unchecked overwrite.
            var n = desired.commonPrefixWith(accepted).length
            if (n > 0 && Character.isHighSurrogate(desired[n - 1])) --n
            val intermediate = desired.substring(0, n)
            val first = change(active, intermediate, current)
            if (first != Result.APPLIED) return first
        }
        return change(active, desired, current)
    }

    private fun request(args: String): String? = try {
        shell(route + args).lineSequence().mapNotNull { response.matchEntire(it)?.groupValues?.get(1) }.singleOrNull()
    } catch (_: Exception) {
        null
    }

    private fun encodeDraft(text: String): String? {
        if (text.isEmpty()) return "-"
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > 4096 || text.any { Character.isISOControl(it) }) return null
        val out = encode(bytes)
        return out.takeIf { it.length <= 5464 && safe64.matches(it) }
    }

    private fun change(active: String, target: String, current: () -> Boolean): Result {
        if (!current()) return Result.CANCELED
        val body = encodeDraft(target) ?: return Result.INPUT_TOO_LONG
        val step = sequence + 1
        val args = " --es field $active --es step $step"
        val sent = request("live_send$args --es body $body")
        if (sent in listOf("no_field", "stale_field", "field_changed", "invalid_text", "unsupported_edit")) {
            stopped = true
            return Result.NOT_READY
        }
        // Even a lost response can mean the command arrived. Read the same step, never write it again.
        repeat(4) { attempt ->
            if (!current()) {
                stopped = true
                return Result.CANCELED
            }
            when (request("live_verify$args")) {
                "confirmed" -> {
                    sequence = step
                    accepted = target
                    return Result.APPLIED
                }
                "waiting", null -> if (attempt < 3) waitForReceipt(90)
                else -> {
                    stopped = true
                    return Result.UNCERTAIN
                }
            }
        }
        stopped = true
        return Result.UNCERTAIN
    }
}

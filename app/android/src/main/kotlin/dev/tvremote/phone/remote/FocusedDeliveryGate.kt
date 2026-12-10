package dev.tvremote.phone.remote

/** A late acknowledgement must belong to the same edit before it advances the draft. */
internal class FocusedDeliveryGate {
    private var seq = 0L
    private var pending: Long? = null
    var uncertain = false
        private set
    val ready: Boolean get() = pending == null && !uncertain

    fun begin(): Long? = if (!ready) null else (++seq).also { pending = it }

    fun finish(ticket: Long, confirmed: Boolean, couldHaveWritten: Boolean): Boolean {
        if (pending != ticket) return false
        pending = null
        uncertain = !confirmed && couldHaveWritten
        return true
    }

    fun reset() {
        pending = null
        uncertain = false
    }
}

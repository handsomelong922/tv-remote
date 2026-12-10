package dev.tvremote.phone.remote

/** A late acknowledgement must belong to the same edit before it advances the draft. */
internal class FocusedDeliveryGate {
    private var seq = 0L
    private var pending: Long? = null
    var uncertain = false
        private set
    val inFlight: Boolean get() = pending != null
    val ready: Boolean get() = !inFlight && !uncertain

    /** A new, explicit ASCII send is independent of an earlier uncertain Unicode edit. */
    fun allowsManualAscii(text: String): Boolean = !inFlight && text.isNotEmpty() && text.all { it <= '\u007f' }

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

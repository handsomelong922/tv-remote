package dev.tvremote.phone.remote

/** A late acknowledgement belongs to one edit; an uncertain TV write is reconciled against the field before another edit. */
internal class FocusedDeliveryGate {
    internal data class UncertainEdit(val candidates: List<String>, val lastTarget: String)
    internal data class Ticket internal constructor(val id: Long, val origin: String, val reconcile: UncertainEdit?)

    private var seq = 0L
    private var pending: Ticket? = null
    var uncertainEdit: UncertainEdit? = null
        private set
    val uncertain: Boolean get() = uncertainEdit != null
    val inFlight: Boolean get() = pending != null
    val ready: Boolean get() = !inFlight && !uncertain

    /** Manual Send keeps its original path and cannot bypass an unresolved live write. */
    fun beginManual(): Ticket? = if (ready) Ticket(++seq, "", null).also { pending = it } else null

    /** A changed live target may reconcile; the same target is never blindly resent. */
    fun beginLive(origin: String, target: String): Ticket? {
        if (inFlight || uncertainEdit?.lastTarget == target) return null
        return Ticket(++seq, origin, uncertainEdit).also { pending = it }
    }

    fun finish(ticket: Ticket, confirmed: Boolean, couldHaveWritten: Boolean, target: String): Boolean {
        if (pending?.id != ticket.id) return false
        pending = null
        val earlier = ticket.reconcile
        uncertainEdit = when {
            confirmed -> null
            couldHaveWritten -> UncertainEdit(
                (if (earlier == null) listOf(ticket.origin) else earlier.candidates).let { it + target }.distinct(),
                target
            )
            earlier != null -> UncertainEdit(earlier.candidates, target)
            else -> null
        }
        return true
    }

    fun reset() {
        pending = null
        uncertainEdit = null
    }
}

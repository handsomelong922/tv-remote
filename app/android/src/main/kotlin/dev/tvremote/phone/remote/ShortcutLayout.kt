package dev.tvremote.phone.remote

internal enum class ShortcutSlot { TOP, MORE, HIDDEN }

/** Order and visibility are local to the phone. Unknown IDs are dropped and new upstream buttons remain discoverable. */
internal data class ShortcutLayout(val top: List<String>, val more: List<String>, val hidden: List<String>) {
    fun items(slot: ShortcutSlot): List<String> = when (slot) {
        ShortcutSlot.TOP -> top
        ShortcutSlot.MORE -> more
        ShortcutSlot.HIDDEN -> hidden
    }

    private fun withItems(slot: ShortcutSlot, ids: List<String>): ShortcutLayout = when (slot) {
        ShortcutSlot.TOP -> copy(top = ids)
        ShortcutSlot.MORE -> copy(more = ids)
        ShortcutSlot.HIDDEN -> copy(hidden = ids)
    }

    fun place(id: String, dest: ShortcutSlot): ShortcutLayout {
        val src = ShortcutSlot.entries.firstOrNull { id in items(it) } ?: return this
        if (src == dest || dest == ShortcutSlot.TOP && top.size >= TOP_LIMIT) return this
        return withItems(src, items(src) - id).withItems(dest, items(dest) + id)
    }

    fun shift(id: String, by: Int): ShortcutLayout {
        if (by != -1 && by != 1) return this
        val slot = ShortcutSlot.entries.firstOrNull { id in items(it) } ?: return this
        val ids = items(slot).toMutableList()
        val pos = ids.indexOf(id)
        val next = pos + by
        if (next !in ids.indices) return this
        java.util.Collections.swap(ids, pos, next)
        return withItems(slot, ids)
    }

    fun swap(a: String, b: String): ShortcutLayout {
        val all = top + more + hidden
        if (a == b || a !in all || b !in all) return this
        fun swapped(ids: List<String>) = ids.map { if (it == a) b else if (it == b) a else it }
        return ShortcutLayout(swapped(top), swapped(more), swapped(hidden))
    }

    fun encode(): String = ShortcutSlot.entries.joinToString(";") { items(it).joinToString(",") }

    companion object {
        const val TOP_LIMIT = 3                      // The fourth button is always More, even with every shortcut hidden.

        fun read(saved: String, top: List<String>, more: List<String>): ShortcutLayout {
            val all = (top + more).toSet()
            val seen = HashSet<String>()
            val groups = saved.split(';')
            fun group(i: Int): List<String> = groups.getOrNull(i).orEmpty().split(',').filter { it in all && seen.add(it) }
            val pins = group(0)
            val overflow = pins.drop(TOP_LIMIT)
            val drawer = group(1) + overflow
            val hidden = group(2)
            val restoredTop = (pins.take(TOP_LIMIT) + top.filter { it !in seen }).take(TOP_LIMIT)
            seen.addAll(restoredTop)
            return ShortcutLayout(restoredTop, drawer + (top + more).filter { seen.add(it) }, hidden)
        }
    }
}

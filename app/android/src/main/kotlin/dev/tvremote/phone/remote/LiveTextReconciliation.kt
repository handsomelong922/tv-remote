package dev.tvremote.phone.remote

internal data class LiveTextPatch(val previous: String, val alternatives: List<String>, val typed: String)

/** Build a suffix-only edit from states the TV may contain; never assume the latest phone target was applied. */
internal fun reconcileLiveText(candidates: List<String>, target: String): LiveTextPatch? {
    val possible = candidates.distinct()
    if (possible.isEmpty()) return null
    val all = possible + target
    val first = all.first()
    var common = 0
    while (common < first.length && all.all { common < it.length && it[common] == first[common] }) common++
    while (common > 0) {
        if (Character.isHighSurrogate(first[common - 1])) {
            common--
            continue
        }
        val overlapsCandidate = possible.any { shorter ->
            possible.any { longer ->
                longer.length > shorter.length && shorter.endsWith(longer.substring(common))
            }
        }
        if (!overlapsCandidate) break
        common--
    }
    val previous = possible.map { it.substring(common) }.distinct().sortedByDescending { it.length }
    if (previous.isEmpty()) return null
    return LiveTextPatch(previous.first(), previous.drop(1), target.substring(common))
}

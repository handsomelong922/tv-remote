package dev.tvremote.phone.picker

internal const val STARTUP_TV = "forkStartupTv"

/** A missing or forgotten selection never falls through to a different saved TV. */
internal fun startupTv(selected: String, saved: List<String>, launcher: Boolean): String? =
    selected.takeIf { launcher && it.isNotEmpty() && it in saved }

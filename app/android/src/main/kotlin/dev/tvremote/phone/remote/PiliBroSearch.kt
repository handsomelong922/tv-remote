package dev.tvremote.phone.remote

import java.net.URLEncoder

/** Explicit "Search in PiliBro" action. It neither changes the TV keyboard nor inserts editor text. */
internal object PiliBroSearch {
    enum class Result { OPENED, NOT_INSTALLED, INVALID, CANCELED, NOT_CONFIRMED }
    private val packages = listOf("org.BroTech.gege.pilibro", "org.BroTech.gege.pilibro.jiejie.daren")
    private val ok = Regex("""(?m)^(Status: ok|Warning: Activity not started, intent has been delivered to currently running top-most instance\.)\s*$""")

    fun open(text: String, current: () -> Boolean, shell: (String) -> String): Result {
        if (text.isBlank() || text.length > 3000 || text.any { Character.isISOControl(it) }) return Result.INVALID
        val value = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
        if (value.length > 3000) return Result.INVALID
        if (!current()) return Result.CANCELED
        return try {
            val pkg = packages.firstOrNull { p ->
                current() && shell("pm path $p").lineSequence().any { it.startsWith("package:") }
            }
            if (!current()) return Result.CANCELED
            if (pkg == null) return Result.NOT_INSTALLED
            val out = shell("am start -W -a android.intent.action.VIEW -d 'bilibili://search/?keyword=$value' -p $pkg")
            if (!out.contains("Error:") && ok.containsMatchIn(out)) Result.OPENED else Result.NOT_CONFIRMED
        } catch (_: Exception) {
            Result.NOT_CONFIRMED
        }
    }
}

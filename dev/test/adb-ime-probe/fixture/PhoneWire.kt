package dev.tvremote.phone.remote

import java.util.Base64

/* Exercise real parsing and payload generation from the phone's source against a real Android editor. */
fun main(args: Array<String>) {
    val encode = { bytes: ByteArray -> Base64.getUrlEncoder().encodeToString(bytes) }
    val shell: (String) -> String = { cmd ->
        val proc = ProcessBuilder(args[0], "-s", args[1], "shell", cmd).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        if (proc.waitFor() != 0) throw java.io.IOException("ADB failed")
        output
    }
    if (args[2] == "--live") {
        val live = GuardedLiveClient(shell, encode)
        for (draft in args.drop(3)) {
            val result = live.update(draft) { true }
            println(result.name)
            check(result == GuardedLiveClient.Result.APPLIED) { "Phone live pipeline failed: $result" }
        }
    } else {
        println(AdbImeManual.send(args[2], encode, { true }, shell).name)
    }
}

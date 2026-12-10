package dev.tvremote.phone.remote

import java.util.Base64

/* Exercise real parsing and payload generation from the phone's source against a real Android editor. */
fun main(args: Array<String>) {
    val shell: (String) -> String = { cmd ->
        val proc = ProcessBuilder(args[0], "-s", args[1], "shell", cmd).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        if (proc.waitFor() != 0) throw java.io.IOException("ADB failed")
        output
    }
    if (args.size == 4 && args[3] == "pili")
        println(PiliBroSearch.open(args[2], { true }, shell).name)
    else if (args.size == 4 && args[3] == "check")
        println(AdbImeManual.check(shell).name)
    else
        println(AdbImeManual.send(args[2], { Base64.getUrlEncoder().encodeToString(it) }, { true }, shell).name)
}

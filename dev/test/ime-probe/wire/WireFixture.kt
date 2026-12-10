package dev.tvremote.core.picture

import dev.tvremote.core.adb.Adb
import java.io.File

fun main(args: Array<String>) {
    require(args.size == 6 && args[1] == "emulator-5554")
    val adb = Adb(args[0], args[1])
    val bytes = File(args[2]).readBytes()
    val start = System.nanoTime()
    // Sends explicit, fixed synthetic fixture text and prints only the production result.
    println(FocusedTextEdit.apply(adb, bytes, args[3], args[4], {
        System.nanoTime() - start < java.util.concurrent.TimeUnit.SECONDS.toNanos(8)
    }, live = args[5] == "live").name.lowercase())
}

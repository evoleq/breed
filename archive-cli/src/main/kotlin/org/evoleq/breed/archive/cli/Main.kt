package org.evoleq.breed.archive.cli

import org.evoleq.breed.archive.*
import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/** Fixed exit codes only. No raw diagnostics, pathnames, or data may reach a caller's console. */
fun main(args: Array<String>) {
    val quiet = PrintStream(OutputStream.nullOutputStream())
    System.setOut(quiet)
    System.setErr(quiet)
    Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
    exitProcess(inventoryCommand(args))
}

fun inventoryCommand(args: Array<String>): Int {
    // Both names are deliberately read-only. There is no rescue/delivery command in M1.1.
    if (args.size != 5 || args[0] != "--config" || args[2] !in setOf("inventory", "dry-run") ||
        args[3] != "--report") return 20
    val config: InventoryConfiguration
    val report: Path
    try {
        config = InventoryConfiguration.load(Path.of(args[1]))
        report = Path.of(args[4]).toAbsolutePath().normalize()
        val file = Path.of(args[1]).toAbsolutePath().normalize()
        if (file.startsWith(report)) return 20
    } catch (_: Exception) { return 20 }
    return try {
        validateLocalReport(report, config.request)
        val observation = InventoryScanner().inventory(config.request)
        writeLocalReport(report, observation, config.request)
        if (observation.gaps.isEmpty()) 0 else 10
    } catch (_: Exception) { 30 }
}

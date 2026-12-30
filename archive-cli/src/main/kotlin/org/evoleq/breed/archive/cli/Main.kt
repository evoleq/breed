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
    exitProcess(archiveCommand(args))
}

fun archiveCommand(args: Array<String>): Int = when (args.getOrNull(2)) {
    "rescue" -> rescueCommand(args)
    "approval-digest" -> approvalCommand(args)
    else -> inventoryCommand(args)
}

fun rescueCommand(args: Array<String>): Int {
    if (args.size != 5 || args[0] != "--config" || args[2] != "rescue" || args[3] != "--selection") return 20
    return try {
        RescueService().rescue(InventoryConfiguration.load(Path.of(args[1])), RescueSelection.load(Path.of(args[4])))
        0
    } catch (error: RescueFailure) {
        when (error.code) {
            RescueCode.APPROVAL_REQUIRED -> 40
            RescueCode.POLICY_BLOCKED -> 41
            RescueCode.SOURCE_CHANGED -> 42
            RescueCode.TOOL_MISMATCH, RescueCode.ENCRYPTION_FAILED -> 43
            else -> 44
        }
    } catch (_: Exception) { 20 }
}

private fun approvalCommand(args: Array<String>): Int {
    if (args.size != 7 || args[0] != "--config" || args[3] != "--selection" || args[5] != "--report") return 20
    return try {
        val config = InventoryConfiguration.load(Path.of(args[1]))
        val report = Path.of(args[6]).toAbsolutePath().normalize()
        if (config.source?.startsWith(report) == true || config.rescue?.spool?.let {
            it.startsWith(report) || report.startsWith(it)
        } == true) return 20
        writeApprovalDigest(report, RescueSelection.load(Path.of(args[4])), config.request)
        0
    } catch (_: Exception) { 20 }
}

fun inventoryCommand(args: Array<String>): Int {
    // Both names remain deliberately read-only; rescue is a separate capability above.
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

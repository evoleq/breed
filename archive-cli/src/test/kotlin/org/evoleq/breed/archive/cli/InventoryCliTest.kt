package org.evoleq.breed.archive.cli

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties

private class Fixture : AutoCloseable {
    val root: Path = Files.createTempDirectory("breed77-synthetic-cli-")
    val source: Path = Files.createDirectory(root.resolve("source"))
    val report: Path = Files.createDirectory(root.resolve("report"),
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val config: Path = root.resolve("archive.properties")
    init {
        Files.writeString(config, "schema=1\nroots=1\nroot.1.path=source\ndestination.path=not-created\n")
        Files.writeString(source.resolve("pilot.properties"),
            "project=invented-project\nmission=invented-mission\nruntimeDirectory=missing-state\n")
    }
    fun args(command: String = "inventory") = arrayOf("--config", config.toString(), command, "--report", report.toString())
    override fun close() { root.toFile().deleteRecursively() }
}

/** Calls the command boundary in-process, never launches a CLI, role, service, network or real scan. */
private fun silentCommand(args: Array<String>): Int {
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    val previousOut = System.out
    val previousErr = System.err
    return try {
        System.setOut(PrintStream(out)); System.setErr(PrintStream(err))
        inventoryCommand(args).also {
            check(out.size() == 0 && err.size() == 0) { "Command leaked synthetic data" }
        }
    } finally { System.setOut(previousOut); System.setErr(previousErr) }
}

private fun writesOnlyPrivateInventoryAndKeepsDestinationInert() = Fixture().use { f ->
    val before = Files.readAllBytes(f.source.resolve("pilot.properties"))
    check(silentCommand(f.args()) == 10)
    val props = Properties().apply { Files.newBufferedReader(f.report.resolve("inventory.properties")).use(::load) }
    check(props.getProperty("operation") == "inventory-dry-run")
    check(props.getProperty("mission.0.mission") == "invented-mission")
    check(props.getProperty("mission.0.activity") == "unknown")
    check(props.getProperty("consistentSnapshot") == "false")
    check(before.contentEquals(Files.readAllBytes(f.source.resolve("pilot.properties"))))
    check(!Files.exists(f.source.resolve("missing-state")))
    check(!Files.exists(f.root.resolve("not-created")))
    check(Files.exists(f.report.resolve("inventory.complete")))
}

private fun dryRunIsAnIdenticalReadOnlyOperation() = Fixture().use { f ->
    check(silentCommand(f.args("dry-run")) == 10)
    check(Files.exists(f.report.resolve("inventory.properties")))
    check(!Files.exists(f.source.resolve("missing-state")))
}

private fun rejectsWrongCommandsAndArguments() = Fixture().use { f ->
    for (command in listOf("rescue", "deliver", "restore", "run")) check(silentCommand(f.args(command)) == 20)
    check(silentCommand(emptyArray()) == 20)
    check(silentCommand(f.args() + "--unexpected") == 20)
    check(!Files.exists(f.report.resolve("inventory.properties")))
}

private fun invalidSettingsAndMissingConfigStaySilent() = Fixture().use { f ->
    Files.writeString(f.config, "schema=1\nroots=bad_FAKE_SECRET\n")
    check(silentCommand(f.args()) == 20)
    Files.delete(f.config)
    check(silentCommand(f.args()) == 20)
    check(Files.list(f.report).use { it.count() } == 0L)
}

private fun rawMissionSettingsNeverAppearInReport() = Fixture().use { f ->
    Files.writeString(f.source.resolve("pilot.properties"),
        "project=invented\nmission=invented\nruntimeDirectory=missing\nsecret=FAKE_NEVER_VALID_SECRET\n")
    check(silentCommand(f.args()) == 10)
    check("FAKE_NEVER_VALID_SECRET" !in Files.readString(f.report.resolve("inventory.properties")))
}

private fun reportOverlapAndOverwriteAreRejected() = Fixture().use { f ->
    check(silentCommand(arrayOf("--config", f.config.toString(), "inventory", "--report", f.source.toString())) == 30)
    check(!Files.exists(f.source.resolve("inventory.properties")))
    check(silentCommand(f.args()) == 10)
    val before = Files.readAllBytes(f.report.resolve("inventory.properties"))
    check(silentCommand(f.args()) == 30)
    check(before.contentEquals(Files.readAllBytes(f.report.resolve("inventory.properties"))))
}

private fun insecureAndLinkedReportDirectoriesAreRejected() = Fixture().use { f ->
    Files.setPosixFilePermissions(f.report, PosixFilePermissions.fromString("rwxr-xr-x"))
    check(silentCommand(f.args()) == 30)
    check(Files.list(f.report).use { it.count() } == 0L)
    Files.setPosixFilePermissions(f.report, PosixFilePermissions.fromString("rwx------"))
    val alias = Files.createSymbolicLink(f.root.resolve("alias"), f.report)
    check(silentCommand(arrayOf("--config", f.config.toString(), "inventory", "--report", alias.toString())) == 30)
    check(Files.list(f.report).use { it.count() } == 0L)
}

fun main() {
    val checks = listOf(::writesOnlyPrivateInventoryAndKeepsDestinationInert, ::dryRunIsAnIdenticalReadOnlyOperation,
        ::rejectsWrongCommandsAndArguments, ::invalidSettingsAndMissingConfigStaySilent,
        ::rawMissionSettingsNeverAppearInReport, ::reportOverlapAndOverwriteAreRejected,
        ::insecureAndLinkedReportDirectoriesAreRejected)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS archive-cli: ${checks.size} focused synthetic scenarios")
}

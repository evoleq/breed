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
private fun silentCommand(args: Array<String>, command: (Array<String>) -> Int = ::inventoryCommand): Int {
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    val previousOut = System.out
    val previousErr = System.err
    return try {
        System.setOut(PrintStream(out)); System.setErr(PrintStream(err))
        command(args).also {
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

private fun localApprovalDigestDoesNotReadSelectedDataOrStartRescue() = Fixture().use { f ->
    val selection = f.root.resolve("selection.properties")
    Files.writeString(selection, """
        schema=1
        project=invented
        mission=invented
        classification=SYNTHETIC
        classificationReason=Invented fixture
        coordination.reference=Invented owner-coordinated scope
        quiescenceConfirmed=true
        contentsApproved=true
        spoolId=11111111-1111-1111-1111-111111111111
        recipientSetSha256=${"a".repeat(64)}
        files=1
        file.1.path=source/does-not-exist.bin
        file.1.bytes=1
        file.1.sha256=${"b".repeat(64)}
    """.trimIndent())
    val args = arrayOf("--config", f.config.toString(), "approval-digest", "--selection", selection.toString(),
        "--report", f.report.toString())
    check(silentCommand(args, ::archiveCommand) == 0)
    check(Files.readString(f.report.resolve("selection.sha256")).trim().matches(Regex("[0-9a-f]{64}")))
    check(!Files.exists(f.source.resolve("does-not-exist.bin")))
    check(!Files.exists(f.root.resolve("not-created")))
    check(silentCommand(args, ::archiveCommand) == 20)
    Files.writeString(f.config, """
        schema=1
        roots=1
        root.1.path=source
        spool.path=spool-not-created
        spool.id=11111111-1111-1111-1111-111111111111
        spool.localPersistentConfirmed=true
        age.path=age-not-invoked
        age.version=v1.4.0
        age.sha256=${"c".repeat(64)}
        age.recipients=recipients-not-opened
        age.recipients.sha256=${"a".repeat(64)}
    """.trimIndent())
    check(silentCommand(arrayOf("--config", f.config.toString(), "rescue", "--selection", selection.toString()),
        ::archiveCommand) == 40)
    check(!Files.exists(f.root.resolve("spool-not-created")))
}

private fun malformedRescueNeverPrintsPathsOrData() = Fixture().use { f ->
    check(silentCommand(arrayOf("--config", f.config.toString(), "rescue", "--selection", "INVENTED_PRIVATE_PATH"),
        ::archiveCommand) == 44)
    check(silentCommand(arrayOf("--config", f.config.toString(), "rescue", "--report", f.report.toString()),
        ::archiveCommand) == 20)
}

private fun deliveryAndRestoreInvocationErrorsStaySilent() = Fixture().use { f ->
    for (command in listOf("deliver", "recover", "delivery-status")) {
        check(silentCommand(arrayOf("--config", f.config.toString(), command, "--package", "../INVENTED_PRIVATE_PATH"), ::archiveCommand) == 20)
        check(silentCommand(arrayOf("--config", f.config.toString(), command, "--report", f.report.toString()), ::archiveCommand) == 20)
    }
    check(silentCommand(arrayOf("--restore-config", f.config.toString(), "restore", "--package", "../INVENTED_PRIVATE_PATH"), ::archiveCommand) == 20)
    val config = f.root.resolve("restore.properties")
    Files.writeString(config, "schema=1\narchive.path=missing\noutput.layout=original-tree-unsupported\n")
    check(silentCommand(arrayOf("--restore-config", config.toString(), "restore", "--package", "11111111-1111-1111-1111-111111111111"), ::archiveCommand) == 20)
    check(!Files.exists(f.root.resolve("missing")))
}

private fun validConfigurationRuntimeFailuresAreNotInputErrors() = Fixture().use { f ->
    Files.writeString(f.config, """
        schema=1
        roots=1
        root.1.path=source
        spool.path=missing-spool
        spool.id=11111111-1111-1111-1111-111111111111
        spool.localPersistentConfirmed=true
        age.path=unused-age
        age.version=v1.4.0
        age.sha256=${"a".repeat(64)}
        age.recipients=unused-recipients
        age.recipients.sha256=${"b".repeat(64)}
        destination.path=missing-destination
        destination.expectedId=22222222-2222-2222-2222-222222222222
    """.trimIndent())
    check(silentCommand(arrayOf("--config", f.config.toString(), "deliver", "--package", "33333333-3333-3333-3333-333333333333"), ::archiveCommand) == 53)
    val restore = f.root.resolve("restore.properties")
    Files.writeString(restore, """
        schema=1
        archive.path=missing-archive
        archive.kind=DESTINATION
        archive.id=22222222-2222-2222-2222-222222222222
        output.path=missing-output
        output.layout=indexed-v1
        age.path=unused-age
        age.version=v1.4.0
        age.sha256=${"a".repeat(64)}
        identity.path=unused-key
        identity.sha256=${"b".repeat(64)}
    """.trimIndent())
    check(silentCommand(arrayOf("--restore-config", restore.toString(), "restore", "--package", "33333333-3333-3333-3333-333333333333"), ::archiveCommand) == 61)
    check(!Files.exists(f.root.resolve("missing-destination")) && !Files.exists(f.root.resolve("missing-output")))
}

private fun continuousParsingAndFailuresNeverExposeInputs() = Fixture().use { f ->
    val id = "33333333-3333-3333-3333-333333333333"
    val base = arrayOf("--continuous-config", f.root.resolve("invented-missing.properties").toString())
    val invalid = listOf(arrayOf("queue-status"), arrayOf("unknown", "--registration", id),
        arrayOf("queue-plan", "--registration", "bad", "--capture", id, "--report", f.report.toString()),
        arrayOf("queue-archive", "--registration", id, "--capture", id, "--approval", "wrong"),
        arrayOf("queue-deliver", "--registration", id, "--capture", id))
    invalid.forEach { check(silentCommand(base + it, ::archiveCommand) == 20) }
    check(!Files.exists(f.root.resolve("invented-missing.properties")))
}

fun main() {
    val checks = listOf(::writesOnlyPrivateInventoryAndKeepsDestinationInert, ::dryRunIsAnIdenticalReadOnlyOperation,
        ::rejectsWrongCommandsAndArguments, ::invalidSettingsAndMissingConfigStaySilent,
        ::rawMissionSettingsNeverAppearInReport, ::reportOverlapAndOverwriteAreRejected,
        ::insecureAndLinkedReportDirectoriesAreRejected, ::localApprovalDigestDoesNotReadSelectedDataOrStartRescue,
        ::malformedRescueNeverPrintsPathsOrData, ::deliveryAndRestoreInvocationErrorsStaySilent,
        ::validConfigurationRuntimeFailuresAreNotInputErrors, ::continuousParsingAndFailuresNeverExposeInputs)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS archive-cli: ${checks.size} focused synthetic scenarios")
}

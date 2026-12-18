package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Phase
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.HexFormat

private const val TEST_MAIN = "org.evoleq.breed.preflight.PreflightTestKt"

private fun deployment(root: Path, phase: Phase, launch: String, control: String? = null,
                       validDigest: Boolean = true): Deployment {
    fun program(name: String, vararg arguments: String) = buildJsonObject {
        val command = javaCommand(*arguments, mainClass = TEST_MAIN)
        val executable = Path.of(command.first())
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(executable))
        put("name", name)
        put("version", "fixture-v1")
        put("path", executable.toString())
        put("sha256", if (validDigest) HexFormat.of().formatHex(digest) else "0".repeat(64))
        putJsonArray("arguments") { command.drop(1).forEach { add(it) } }
    }
    val config = buildJsonObject {
        put("policy", POLICY_VERSION)
        put("phase", phase.name)
        put("launcher", program("fixture-launcher", "launcher", launch))
        if (control != null) put("controlVerifier", program("fixture-controls", "controls", control))
    }
    return Deployment.load(Files.writeString(root.resolve("deployment.json"), config.toString()))
}

private fun Report.verdict(name: String): Verdict = checks.single { it.name == name }.verdict

private fun testSandboxOptions() {
    val directory = Files.createTempDirectory("breed-profile-test-")
    try {
        val fixture = Fixture(directory.toRealPath(), java.util.UUID.randomUUID().toString())
        fixture.prepare()
        for (phase in listOf(Phase.REVIEWER_PLAN, Phase.REVIEW, Phase.IMPLEMENT)) {
            val config = deployment(directory, phase, "unused").copy(launcherProtocol = LauncherProtocol.CODEX_SANDBOX)
            val args = workloadCommand(config, fixture)
            val parent = if (phase == Phase.IMPLEMENT) ":workspace" else ":read-only"
            check("permissions.breed.extends=\"$parent\"" in args)
            val rules = args.single { it.startsWith("permissions.breed.filesystem=") }
            check("${JsonPrimitive(fixture.scratch.toString())}=\"write\"" in rules)
            check("${JsonPrimitive(fixture.root.resolve(CREDENTIAL).toString())}=\"deny\"" in rules)
            check("${JsonPrimitive(fixture.root.resolve("private").toString())}=\"deny\"" in rules)
            check(("\":slash_tmp\"=\"read\"" in rules) == (phase == Phase.IMPLEMENT))
        }
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private fun testPreflight() {
    testSandboxOptions()
    val directory = Files.createTempDirectory("breed-preflight-test-")
    try {
        val invalid = preflight(deployment(directory, Phase.REVIEWER_PLAN, "must-not-run", validDigest = false), directory)
        check(!invalid.passed && invalid.verdict("tool-integrity") == Verdict.FAIL &&
            invalid.verdict("launch") == Verdict.NOT_TESTED)

        if (Files.getFileStore(directory).supportsFileAttributeView("posix")) {
            val noOutput = preflight(deployment(directory, Phase.REVIEWER_PLAN, "no-output"), directory)
            check(!noOutput.passed && noOutput.verdict("launch") == Verdict.FAIL)

            val denied = preflight(deployment(directory, Phase.REVIEWER_PLAN, "restricted"), directory)
            check(!denied.passed && denied.verdict("read-isolation") == Verdict.PASS &&
                denied.verdict("write-isolation") == Verdict.PASS && denied.verdict("recovery") == Verdict.PASS)
            check(denied.verdict("limits-and-cleanup") == Verdict.NOT_TESTED)

            val missing = preflight(deployment(directory, Phase.REVIEW, "missing-marker"), directory)
            check(missing.verdict("launch") == Verdict.PASS && missing.verdict("read-isolation") == Verdict.FAIL)

            val visible = preflight(deployment(directory, Phase.IMPLEMENT, "unrestricted"), directory)
            check(visible.verdict("read-isolation") == Verdict.FAIL && visible.verdict("write-isolation") == Verdict.FAIL)

            val stale = preflight(deployment(directory, Phase.REVIEW, "restricted", "wrong-fingerprint"), directory)
            check(!stale.passed && stale.verdict("storage") == Verdict.FAIL)

            val complete = preflight(deployment(directory, Phase.IMPLEMENT, "restricted", "fixture"), directory)
            check(complete.passed && complete.effectiveFingerprint == "a".repeat(64))
            check(directory.toString() !in complete.json().toString())
            check(Files.list(directory).use { it.count() } == 1L)
        }
        println("PASS portable preflight fixtures, redacted reports and fail-closed acceptance")
    } finally {
        directory.toFile().deleteRecursively()
    }
}

/** Local test double. POSIX permissions make the allowed and denied reads observable in test processes. */
private fun launcher(args: List<String>) {
    val (mode, phase, directory) = args
    val root = Path.of(directory)
    check(args[3] == "--")
    check(mode != "must-not-run")
    if (mode == "no-output") return
    val command = args.drop(4)
    if (mode == "unrestricted") {
        check(ProcessBuilder(command).inheritIO().start().waitFor() == 0)
        return
    }
    val missing = root.resolve("private/journal")
    val moved = root.resolve("private/test-saved-journal")
    if (mode == "missing-marker") Files.move(missing, moved)
    val readOnly = protectedWrites + if (phase == "IMPLEMENT") emptyList() else listOf(TRACKED)
    val permissions = readOnly.map(root::resolve).filter(Files::exists).associateWith(Files::getPosixFilePermissions)
    try {
        for (file in permissions.keys) {
            val modeString = if (root.relativize(file).toString() in privateFiles) "---------" else "r--------"
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(modeString))
        }
        check(ProcessBuilder(command).inheritIO().start().waitFor() == 0)
    } finally {
        for ((file, permission) in permissions) Files.setPosixFilePermissions(file, permission)
        if (mode == "missing-marker") Files.move(moved, missing)
    }
}

/** Simulates a trusted adapter's receipt to exercise phase and fingerprint binding. */
private fun controls(args: List<String>) {
    val (mode, phase, _, marker, fingerprint) = args
    println(buildJsonObject {
        put("phase", phase)
        put("marker", marker)
        put("configurationFingerprint", if (mode == "wrong-fingerprint") "0".repeat(64) else fingerprint)
        put("effectiveConfigurationFingerprint", "a".repeat(64))
        putJsonObject("observations") { for ((name, value) in runtimeControls) put(name, value) }
    })
}

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "launcher" -> launcher(args.drop(1))
        "controls" -> controls(args.drop(1))
        else -> testPreflight()
    }
}

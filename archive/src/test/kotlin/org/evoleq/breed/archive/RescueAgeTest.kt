package org.evoleq.breed.archive

import java.io.*
import java.nio.file.*
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Focused local encryption adapter test only. Never starts the archive application or reads host keys. */
private class AgeFixture(val tools: Path) : AutoCloseable {
    val root: Path = Files.createTempDirectory("breed77-synthetic-age-")
    val executable = tools.resolve("age")
    val keygen = tools.resolve("age-keygen")
    val identity = root.resolve("invented-test-identity")
    val recipients = root.resolve("invented-test-recipients")
    init {
        // Pinned Linux-amd64 files from the verified official v1.4.0 release archive; no system install.
        check(sha256(Files.readAllBytes(executable)) == "6626cb0c408c915ed7a0142e07a372407b7026acc851ae9850bdfed17f5707af")
        check(sha256(Files.readAllBytes(keygen)) == "bcc001aa922dd062ebc8a83385abac101737e3cab7e7efc316097c374fabb7e3")
        run(listOf(keygen.toString(), "-o", identity.toString()))
        Files.write(recipients, run(listOf(keygen.toString(), "-y", identity.toString())))
    }
    fun settings(exe: Path = executable, version: String = "v1.4.0", timeout: Long = 2): AgeConfiguration =
        AgeConfiguration(exe, version, sha256(Files.readAllBytes(exe)), recipients,
            sha256(Files.readAllBytes(recipients)), timeout)

    fun run(args: List<String>): ByteArray {
        val builder = ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD)
        builder.environment().apply { clear(); put("PATH", ""); put("GOMAXPROCS", "1") }
        val process = builder.start()
        process.outputStream.close()
        try {
            val data = process.inputStream.readNBytes(65_537)
            check(data.size <= 65_536 && process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0)
            return data
        } finally { if (process.isAlive) process.destroyForcibly() }
    }
    fun script(body: String): Path = root.resolve("invented-tool-${Files.list(root).use { it.count() }}").also {
        Files.writeString(it, "#!/bin/sh\nif [ \"\$1\" = '--version' ]; then printf 'v1.4.0\\n'; exit 0; fi\n$body\n")
        check(it.toFile().setExecutable(true, true))
    }
    override fun close() { root.toFile().deleteRecursively() }
}

private fun adapterRoundTripAndTamperRejection(tools: Path) = AgeFixture(tools).use { f ->
    val original = "Invented reviewed bytes only".toByteArray()
    val out = ByteArrayOutputStream()
    AgeEncryption(f.settings()).encrypt({ it.write(original) }, out, 65_536)
    val encrypted = out.toByteArray()
    check(encrypted.toString(Charsets.US_ASCII).startsWith("age-encryption.org/v1"))
    check(!encrypted.contentEquals(original))
    val cipher = f.root.resolve("invented-ciphertext").also { Files.write(it, encrypted) }
    val restored = f.run(listOf(f.executable.toString(), "--decrypt", "--identity", f.identity.toString(), cipher.toString()))
    check(restored.contentEquals(original))
    encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
    Files.write(cipher, encrypted)
    check(runCatching { f.run(listOf(f.executable.toString(), "--decrypt", "--identity", f.identity.toString(), cipher.toString())) }.isFailure)
}

private fun pinsAndNativeRecipientsAreEnforced(tools: Path) = AgeFixture(tools).use { f ->
    fun failure(config: AgeConfiguration): RescueCode {
        val error = runCatching { AgeEncryption(config).encrypt({ it.write(byteArrayOf(1)) }, ByteArrayOutputStream(), 65_536) }.exceptionOrNull()
        check(error is RescueFailure)
        return error.code
    }
    check(failure(f.settings().copy(executableSha256 = "f".repeat(64))) == RescueCode.TOOL_MISMATCH)
    Files.writeString(f.recipients, "age1plugin1not-a-native-recipient\n")
    check(failure(f.settings()) == RescueCode.POLICY_BLOCKED)
    check(failure(f.settings().copy(recipientsSha256 = "e".repeat(64))) == RescueCode.TOOL_MISMATCH)
    val wrongVersion = f.script("exit 0").also { Files.writeString(it, "#!/bin/sh\nprintf 'v0.0.0\\n'\n") }
    check(failure(f.settings(exe = wrongVersion)) == RescueCode.TOOL_MISMATCH)
}

private fun processFailureOutputBudgetAndTimeoutStaySilent(tools: Path) = AgeFixture(tools).use { f ->
    val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
    val previousOut = System.out; val previousErr = System.err
    try {
        System.setOut(PrintStream(out)); System.setErr(PrintStream(err))
        val broken = f.script("printf 'INVENTED_PRIVATE_DIAGNOSTIC' >&2; exit 7")
        val brokenError = runCatching { AgeEncryption(f.settings(exe = broken)).encrypt({}, ByteArrayOutputStream(), 4096) }.exceptionOrNull()
        check(brokenError is RescueFailure && brokenError.code == RescueCode.ENCRYPTION_FAILED)
        val settings = f.settings(timeout = 1)
        val oversized = runCatching { AgeEncryption(settings).encrypt({ it.write(ByteArray(4096)) }, ByteArrayOutputStream(), 16) }.exceptionOrNull()
        check(oversized is RescueFailure)
        val policy = runCatching { AgeEncryption(settings).encrypt({ throw RescueFailure(RescueCode.POLICY_BLOCKED) },
            ByteArrayOutputStream(), 4096) }.exceptionOrNull()
        check(policy is RescueFailure && policy.code == RescueCode.POLICY_BLOCKED)
        val sleeping = f.script("/bin/sleep 8; exit 1")
        val start = System.nanoTime()
        val timeout = runCatching { AgeEncryption(f.settings(exe = sleeping, timeout = 1)).encrypt({}, ByteArrayOutputStream(), 4096) }.exceptionOrNull()
        check(timeout is RescueFailure && TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 4000)
        check(out.size() == 0 && err.size() == 0)
    } finally { System.setOut(previousOut); System.setErr(previousErr) }
}

private fun decryptionReturnsOnlyFullyAuthenticatedBytes(tools: Path) = AgeFixture(tools).use { f ->
    val archive = Files.createDirectory(f.root.resolve("archive"))
    val id = UUID.randomUUID()
    val original = "Invented authenticated adapter output, not a restored mission".toByteArray()
    val encrypted = ByteArrayOutputStream().also { out -> AgeEncryption(f.settings()).encrypt({ it.write(original) }, out, 65_536) }.toByteArray()
    Files.write(archive.resolve("$id.zip.age"), encrypted)
    val receipt = SpoolReceipt(id, UUID.randomUUID(), encrypted.size.toLong(), sha256(encrypted))
    val config = RestoreConfiguration(archive, ArchiveKind.DESTINATION, UUID.randomUUID(), f.root.resolve("unused-output"),
        "indexed-v1", f.executable, "v1.4.0", sha256(Files.readAllBytes(f.executable)), f.identity,
        sha256(Files.readAllBytes(f.identity)), 2)
    check(AgeDecryption().authenticatedZip(config, receipt).contentEquals(original))
    encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
    Files.write(archive.resolve("$id.zip.age"), encrypted)
    check(runCatching { AgeDecryption().authenticatedZip(config, receipt) }.exceptionOrNull() is TransferFailure)
    check(!Files.exists(config.output))
}

private fun privateIdentityHashModeAndWrongKeyAreEnforced(tools: Path) = AgeFixture(tools).use { f ->
    val archive = Files.createDirectory(f.root.resolve("archive"))
    val id = UUID.randomUUID()
    val encrypted = ByteArrayOutputStream().also { out -> AgeEncryption(f.settings()).encrypt({ it.write(byteArrayOf(7)) }, out, 65_536) }.toByteArray()
    Files.write(archive.resolve("$id.zip.age"), encrypted)
    val receipt = SpoolReceipt(id, UUID.randomUUID(), encrypted.size.toLong(), sha256(encrypted))
    val config = RestoreConfiguration(archive, ArchiveKind.DESTINATION, UUID.randomUUID(), f.root.resolve("unused-output"),
        "indexed-v1", f.executable, "v1.4.0", sha256(Files.readAllBytes(f.executable)), f.identity,
        sha256(Files.readAllBytes(f.identity)), 2)
    check(runCatching { AgeDecryption().authenticatedZip(config.copy(identitySha256 = "f".repeat(64)), receipt) }.isFailure)
    val other = f.root.resolve("other-synthetic-identity")
    f.run(listOf(f.keygen.toString(), "-o", other.toString()))
    check(runCatching { AgeDecryption().authenticatedZip(config.copy(identity = other, identitySha256 = sha256(Files.readAllBytes(other))), receipt) }.isFailure)
    Files.setPosixFilePermissions(f.identity, java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"))
    check(runCatching { AgeDecryption().authenticatedZip(config, receipt) }.exceptionOrNull() is TransferFailure)
}

fun main(args: Array<String>) {
    require(args.size == 1) { "Explicit pinned test tooling directory required" }
    val tools = Path.of(args[0]).toAbsolutePath().normalize()
    adapterRoundTripAndTamperRejection(tools); println("PASS adapterRoundTripAndTamperRejection")
    pinsAndNativeRecipientsAreEnforced(tools); println("PASS pinsAndNativeRecipientsAreEnforced")
    processFailureOutputBudgetAndTimeoutStaySilent(tools); println("PASS processFailureOutputBudgetAndTimeoutStaySilent")
    decryptionReturnsOnlyFullyAuthenticatedBytes(tools); println("PASS decryptionReturnsOnlyFullyAuthenticatedBytes")
    privateIdentityHashModeAndWrongKeyAreEnforced(tools); println("PASS privateIdentityHashModeAndWrongKeyAreEnforced")
    println("PASS age: 5 focused synthetic adapter scenarios; no archive application/E2E")
}

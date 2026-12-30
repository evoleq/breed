package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import org.evoleq.breed.versions.*
import java.time.Instant
import java.io.*
import java.nio.channels.FileChannel
import java.nio.file.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Local-filesystem adapter. The directory is trusted, private project runtime data.
 * Atomic rename + fsync of the file, with a separate lock file. Not a distributed
 * lock, not a power-loss guarantee. On corruption or uncertain effect, fail closed.
 */
class FileMissionStore @JvmOverloads constructor(directory: Path, private val genesis: Cooperation,
    private val capture: LocalFileCapture? = null, private val managed: ManagedStoreContext? = null) : MissionStore {
    private val dir = checkedDirectory(directory, managed)
    private val file = dir.resolve("mission.bin")
    private val lock = dir.resolve("mission.lock")
    init {
        require(genesis.revision == 0L && genesis.journal.isEmpty())
        if (managed != null) {
            managedRequire(ManagedJournal.genesisHash(genesis) == managed.lease.plan.genesis, ManagedCode.DENIED)
            managedRequire(capture != null || managed.lease.plan.archivePolicy == "OFF", ManagedCode.DENIED)
        }
        check(capture != null || !Files.exists(dir.resolve(".breed-capture-required"), LinkOption.NOFOLLOW_LINKS)) {
            "This mission requires the configured local capture adapter"
        }
    }

    override fun <T> transact(change: (Snapshot) -> Update<T>): T =
        if (managed == null) transaction(change) else managed.lease.producer { managed.checkPending(); transaction(change) }

    private fun <T> transaction(change: (Snapshot) -> Update<T>): T = synchronized(localLocks) {
        FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            channel.lock().use {
                val beforeHash = capture?.let { localFileHash(file) }
                capture?.recoverLocally("mission.bin", beforeHash)
                val before = if (Files.exists(file)) read() else { check(managed == null); Snapshot(genesis) }
                val update = change(before)
                if (!Files.exists(file) || update.snapshot != before) write(update.snapshot, beforeHash)
                update.result
            }
        }
    }

    // The operating system drops this lock when the process ends, however it ends.
    override fun startTurn(dispatchId: String): AutoCloseable {
        managed?.lease?.validate()
        val path = turnFile(dispatchId)
        val pin = managed?.lease?.retainTurn()
        val channel = try { FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE) }
            catch (e: Throwable) { pin?.close(); throw e }
        try { checkNotNull(channel.tryLock()) { "Turn lock is taken" } } catch (e: Exception) { channel.close(); pin?.close(); throw e }
        localTurns.add(path)
        return AutoCloseable { try { channel.close(); Files.deleteIfExists(path); localTurns.remove(path) } finally { pin?.close() } }
    }

    override fun turnState(dispatchId: String): TurnState {
        managed?.lease?.validate()
        val path = turnFile(dispatchId)
        // Opening the file a second time in the same process could drop the lock on Linux.
        if (path in localTurns) return TurnState.RUNNING
        val free = try {
            FileChannel.open(path, StandardOpenOption.WRITE).use { it.tryLock() != null }
        } catch (_: NoSuchFileException) { return TurnState.NO_LOCK }
        if (!free) return TurnState.RUNNING
        Files.deleteIfExists(path)
        return TurnState.ENDED
    }

    private fun turnFile(dispatchId: String): Path {
        require(dispatchId.matches(Regex("[A-Za-z0-9-]{1,128}"))) { "Invalid dispatch ID" }
        return dir.resolve("turn-$dispatchId.lock")
    }

    override fun prepareClaim(claim: Claim) { managed?.prepareClaim(claim) }
    override fun prepareRejected(claim: Claim, reply: AgentOutput, reason: String) { managed?.prepareRejected(claim, reply, reason) }

    private fun read(): Snapshot = if (managed == null) Files.newInputStream(file).use { decodeMissionSnapshot(it, genesis) }
        else managed.read(ManagedFiles.read(file, MANAGED_OBJECT_BYTES), genesis)


    private fun write(snapshot: Snapshot, beforeHash: String?) {
        if (managed != null) { managed.write(snapshot, genesis, file, beforeHash, capture); return }
        val temp = Files.createTempFile(dir, "mission-", ".tmp")
        try {
            FileOutputStream(temp.toFile()).use { stream ->
                val output = DataOutputStream(BufferedOutputStream(stream))
                encodeMissionSnapshot(snapshot, genesis, output)
                output.flush(); stream.fd.sync()
            }
            val token = capture?.prepareLocally("mission.bin", beforeHash, temp, snapshot.state.revision, snapshot.state.phase.name)
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            if (token != null) capture?.confirmLocally(token)
        } finally { Files.deleteIfExists(temp) }
    }

    private companion object {
        fun checkedDirectory(path: Path, managed: ManagedStoreContext?): Path {
            val dir = path.toAbsolutePath().normalize()
            if (managed != null) {
                managed.lease.validate(); managedRequire(dir == managed.lease.runtime, ManagedCode.DENIED)
                ManagedFiles.directory(dir); return dir
            }
            refuseManagedRuntime(dir)
            return Files.createDirectories(dir).toRealPath()
        }
        val localLocks = Any()
        val localTurns: MutableSet<Path> = ConcurrentHashMap.newKeySet()
    }
}

/** Inert entrypoint fence, also used BEFORE legacy archive enrollment/config initialization. */
fun refuseManagedRuntime(directory: Path) {
    val dir = directory.toAbsolutePath().normalize()
            // Guard BEFORE createDirectories or status/constructor initialization, including a lost mission marker.
            if (Files.exists(dir.parent.resolve(".breed-managed-root"), LinkOption.NOFOLLOW_LINKS) ||
                Files.exists(dir.resolve(".breed-managed-required"), LinkOption.NOFOLLOW_LINKS))
                throw ManagedFailure(ManagedCode.DENIED)
            if (Files.isRegularFile(dir.resolve("mission.bin"), LinkOption.NOFOLLOW_LINKS)) {
                Files.newInputStream(dir.resolve("mission.bin")).use {
                    val magic = DataInputStream(it).readUTF()
                    if (magic.startsWith("breed-managed-")) throw ManagedFailure(ManagedCode.DENIED)
                }
            }

}

/** Exact v8 encoder shared by legacy writes and managed envelope construction. */
fun encodeMissionSnapshot(snapshot: Snapshot, genesis: Cooperation, target: OutputStream) {
    val output = DataOutputStream(target)
                output.writeUTF("breed-mission-8")
                output.writeUTF(genesis.mission)
                output.writeInt(genesis.turnLimit)
                cooperationRoles.forEach { output.writeUTF(genesis.participants.getValue(it).id) }
                val contract = genesis.verificationContract
                output.writeBoolean(contract != null)
                if (contract != null) {
                    output.writeUTF(contract.repository)
                    output.writeUTF(contract.id)
                    output.writeUTF(contract.verifierId)
                    output.writeBoolean(contract.requireCodeReview)
                }
                require(snapshot.state.journal.size <= 100_000)
                output.writeInt(snapshot.state.journal.size)
                snapshot.state.journal.forEach {
                    output.writeUTF(it.id); output.writeLong(it.revision)
                    output.writeUTF(it.participant.role.name); output.command(it.command); output.messages(it.messages)
                }
                val claim = snapshot.claim
                output.writeBoolean(claim != null)
                if (claim != null) {
                    output.writeUTF(claim.id); output.writeLong(claim.revision)
                    output.writeUTF(claim.participant.role.name); output.writeUTF(claim.runnerId)
                }
                output.usageRecords(snapshot.usage)
                val quotaWait = snapshot.quotaWait
                output.writeBoolean(quotaWait != null)
                if (quotaWait != null) {
                    output.writeUTF(quotaWait.dispatchId)
                    output.writeLong(quotaWait.retryAt.epochSecond)
                    output.writeInt(quotaWait.retryAt.nano)
                }
    output.flush()
}

/** Bounded rejected observation reuses the actual command codec, without an unbounded toString(). */
internal fun encodeManagedRejected(claim: Claim, reply: AgentOutput, reason: String, selection: String): ByteArray =
    ManagedFiles.encode("breed-managed-rejected-source-1", ManagedJournal.MAX_BYTES) { out ->
        out.writeUTF(claim.id); out.writeUTF(selection); out.writeUTF(reason)
        out.command(reply.command); out.messages(reply.messages)
        managedRequire(reply.codeSelections.size <= 10, ManagedCode.CAPACITY)
        out.writeInt(reply.codeSelections.size)
        reply.codeSelections.forEach { c ->
            out.writeUTF(c.path); out.writeInt(c.firstLine); out.writeInt(c.lastLine); out.writeUTF(c.aspect.name); out.writeUTF(c.note)
        }
    }

/** Decodes an already opened journal. The caller owns the stream and source validation. */
fun decodeMissionSnapshot(source: InputStream, genesis: Cooperation): Snapshot =
    decodeMissionSnapshot(source, genesis) {}

fun decodeMissionSnapshot(
    source: InputStream,
    genesis: Cooperation,
    onApplied: (Cooperation) -> Unit
): Snapshot {
    require(genesis.revision == 0L && genesis.journal.isEmpty())
    val input = DataInputStream(BufferedInputStream(source))
    val format = input.readUTF()
    require(format in setOf("breed-mission-1", "breed-mission-2", "breed-mission-3", "breed-mission-4", "breed-mission-5", "breed-mission-6", "breed-mission-7", "breed-mission-8"))
    require(input.readUTF() == genesis.mission && input.readInt() == genesis.turnLimit)
    cooperationRoles.forEach { require(input.readUTF() == genesis.participants.getValue(it).id) }
    val hasCode = format == "breed-mission-7" || format == "breed-mission-8"
    val hasClose = format == "breed-mission-8"
    val contract = if ((format == "breed-mission-6" || hasCode) && input.readBoolean())
        VerificationContract(input.readUTF(), input.readUTF(), input.readUTF(),
            requireCodeReview = hasCode && input.readBoolean()) else null
    require(contract == genesis.verificationContract) { "Verification contract changed" }
    var state = genesis
    val count = input.readInt()
    require(count in 0..100_000)
    repeat(count) {
        val event = Event(genesis.mission, input.readUTF(), input.readLong(),
            genesis.participants.getValue(Role.valueOf(input.readUTF())), input.command(hasCode, hasClose),
            if (format != "breed-mission-1") input.messages() else emptyList())
        state = (evolve(state, event) as? Transition.Applied)?.state ?: error("Invalid journal")
        onApplied(state)
    }
    val claim = if (input.readBoolean()) Claim(input.readUTF(), input.readLong(),
        genesis.participants.getValue(Role.valueOf(input.readUTF())), input.readUTF()) else null
    val usage = if (format in setOf("breed-mission-3", "breed-mission-4", "breed-mission-5", "breed-mission-6", "breed-mission-7", "breed-mission-8")) input.usageRecords() else
        state.journal.filter { it.participant.role != Role.HUMAN }.map {
            UsageRecord(it.id, it.revision, it.participant.role, null, DispatchOutcome.HISTORICAL)
        } + listOfNotNull(claim?.let { UsageRecord(it.id, it.revision, it.participant.role,
            it.runnerId, DispatchOutcome.UNCERTAIN) })
    val quotaWait = if (format in setOf("breed-mission-5", "breed-mission-6", "breed-mission-7", "breed-mission-8") && input.readBoolean())
        QuotaWait(input.readUTF(), Instant.ofEpochSecond(input.readLong(), input.readInt().toLong()))
    else null
    require(quotaWait == null || claim == null)
    require(input.read() == -1)
    if (claim != null) {
        require(claim.revision in 0..state.revision)
        val intervening = state.journal.drop(claim.revision.toInt())
        val beforeStop = if (state.phase == Phase.HALTED) {
            require(intervening.lastOrNull()?.command is Command.Stop)
            intervening.dropLast(1)
        } else {
            require(state.phase.actor == claim.participant.role)
            intervening
        }
        require(beforeStop.all { it.command is Command.SubmitFeedback })
    }
    return Snapshot(state, claim, usage, quotaWait)
}


private fun DataOutputStream.evidence(e: Evidence) {
    writeUTF(e.commit); require(e.references.size <= 10_000); writeInt(e.references.size)
    e.references.forEach(::writeUTF)
    writeInt(e.code.size)
    for (excerpt in e.code) {
        val selection = excerpt.selection
        writeUTF(selection.path)
        writeInt(selection.firstLine)
        writeInt(selection.lastLine)
        writeUTF(selection.aspect.name)
        writeUTF(selection.note)
        writeUTF(excerpt.source)
    }
}

private fun DataOutputStream.ciReceipt(receipt: CiReceipt) {
    writeUTF(receipt.repository); writeUTF(receipt.contractId); writeUTF(receipt.commit)
    writeUTF(receipt.runId); writeUTF(receipt.jobId); writeBoolean(receipt.passed)
    writeUTF(receipt.environment); writeUTF(receipt.artifact)
}
private fun DataInputStream.ciReceipt(): CiReceipt = CiReceipt(
    readUTF(), readUTF(), readUTF(), readUTF(), readUTF(), readBoolean(), readUTF(), readUTF())
private fun DataInputStream.evidence(hasCode: Boolean): Evidence {
    val commit = readUTF(); val count = readInt(); require(count in 0..10_000)
    val references = List(count) { readUTF() }
    val excerpts = if (hasCode) {
        val excerptCount = readInt()
        require(excerptCount in 0..10)
        List(excerptCount) {
            CodeExcerpt(CodeSelection(readUTF(), readInt(), readInt(),
                CodeAspect.valueOf(readUTF()), readUTF()), readUTF())
        }
    } else emptyList()
    return Evidence(commit, references, excerpts)
}
/** Uses the real encoder, so every limit of the journal format counts: text length and number of entries. */
internal fun Event.fitsJournal(): Boolean = try {
    DataOutputStream(OutputStream.nullOutputStream()).run { writeUTF(id); command(command); messages(messages) }
    true
} catch (_: UTFDataFormatException) { false } catch (_: IllegalArgumentException) { false }

private fun DataOutputStream.command(c: Command) {
    when (c) {
        is Command.Propose -> { writeByte(0); writeUTF(c.text) }
        is Command.Agree -> { writeByte(1); writeUTF(c.proposalId) }
        is Command.Approve -> { writeByte(2); writeUTF(c.targetId) }
        is Command.Ask -> { writeByte(3); writeUTF(c.text) }
        is Command.Resolve -> { writeByte(4); writeUTF(c.text) }
        is Command.Handover -> { writeByte(5); evidence(c.evidence) }
        is Command.Review -> { writeByte(6); evidence(c.evidence); writeBoolean(c.accepted); writeUTF(c.explanation) }
        is Command.Stop -> { writeByte(7); writeUTF(c.reason) }
        is Command.Verify -> {
            writeByte(10)
            val receipt = c.receipt
            writeUTF(receipt.repository)
            writeUTF(receipt.contractId)
            writeUTF(receipt.handoverId)
            writeUTF(receipt.commit)
            writeBoolean(receipt.passed)
            writeUTF(receipt.environment)
            writeUTF(receipt.artifact)
        }
        is Command.Close -> {
            writeByte(11)
            writeUTF(c.targetId)
            ciReceipt(c.receipt)
            writeUTF(c.rationale)
            require(c.followUps.size <= 100); writeInt(c.followUps.size)
            c.followUps.forEach(::writeUTF)
        }
        is Command.SubmitFeedback -> {
            writeByte(8)
            writeUTF(c.kind.name)
            writeUTF(c.recipient.name)
            writeUTF(c.gate.name)
            writeUTF(c.text)
            writeUTF(c.source.orEmpty())
            writeUTF(c.repeats.orEmpty())
        }
        is Command.AddressFeedback -> {
            writeByte(9)
            writeUTF(c.feedbackId)
            writeUTF(c.status.name)
            writeUTF(c.explanation)
            writeUTF(c.evidence.orEmpty())
        }
    }
}
private fun DataInputStream.command(hasCode: Boolean, hasClose: Boolean): Command = when (readUnsignedByte()) {
    0 -> Command.Propose(readUTF())
    1 -> Command.Agree(readUTF())
    2 -> Command.Approve(readUTF())
    3 -> Command.Ask(readUTF())
    4 -> Command.Resolve(readUTF())
    5 -> Command.Handover(evidence(hasCode))
    6 -> Command.Review(evidence(hasCode), readBoolean(), readUTF())
    7 -> Command.Stop(readUTF())
    8 -> Command.SubmitFeedback(FeedbackKind.valueOf(readUTF()), Role.valueOf(readUTF()),
        Phase.valueOf(readUTF()), readUTF(), readUTF().ifEmpty { null }, readUTF().ifEmpty { null })
    9 -> Command.AddressFeedback(readUTF(), FeedbackStatus.valueOf(readUTF()),
        readUTF(), readUTF().ifEmpty { null })
    10 -> Command.Verify(VerificationReceipt(readUTF(), readUTF(), readUTF(), readUTF(),
        readBoolean(), readUTF(), readUTF()))
    11 -> {
        require(hasClose)
        val targetId = readUTF()
        val receipt = ciReceipt()
        val rationale = readUTF()
        val count = readInt(); require(count in 0..100)
        Command.Close(targetId, receipt, rationale, List(count) { readUTF() })
    }
    else -> error("Unknown command tag")
}

private fun DataOutputStream.messages(messages: List<Message>) {
    require(messages.size <= 100); writeInt(messages.size)
    messages.forEach { writeUTF(it.to.name); writeUTF(it.text) }
}
private fun DataInputStream.messages(): List<Message> {
    val count = readInt(); require(count in 0..100)
    return List(count) { Message(Role.valueOf(readUTF()), readUTF()) }
}

private fun DataOutputStream.optionalText(value: String?) {
    writeBoolean(value != null); if (value != null) writeUTF(value)
}
private fun DataInputStream.optionalText(): String? = if (readBoolean()) readUTF() else null
private fun DataOutputStream.optionalLong(value: Long?) {
    writeBoolean(value != null); if (value != null) writeLong(value)
}
private fun DataInputStream.optionalLong(): Long? = if (readBoolean()) readLong() else null

private fun DataOutputStream.usageRecords(records: List<UsageRecord>) {
    require(records.size <= 100_000); writeInt(records.size)
    records.forEach { r ->
        writeUTF(r.dispatchId); writeLong(r.revision); writeUTF(r.role.name)
        optionalText(r.runnerId); writeUTF(r.outcome.name); writeUTF(r.report.coverage.name)
        writeInt(r.report.requests.size)
        r.report.requests.forEach { q ->
            writeUTF(q.requestId); writeUTF(q.provider); optionalText(q.model)
            optionalLong(q.inputTokens); optionalLong(q.outputTokens); optionalLong(q.totalTokens)
            optionalText(q.credits?.toPlainString()); optionalText(q.creditUnit); writeUTF(q.evidenceRef)
        }
    }
}
private fun DataInputStream.usageRecords(): List<UsageRecord> {
    val count = readInt(); require(count in 0..100_000)
    return List(count) {
        val id = readUTF(); val revision = readLong(); val role = Role.valueOf(readUTF())
        val runner = optionalText(); val outcome = DispatchOutcome.valueOf(readUTF())
        val coverage = UsageCoverage.valueOf(readUTF())
        val n = readInt(); require(n in 0..1000)
        val requests = List(n) {
            RequestUsage(readUTF(), readUTF(), optionalText(), optionalLong(), optionalLong(),
                optionalLong(), optionalText()?.toBigDecimal(), optionalText(), readUTF())
        }
        UsageRecord(id, revision, role, runner, outcome, UsageReport(coverage, requests))
    }.also { require(it.map { record -> record.dispatchId }.distinct().size == it.size) }
}

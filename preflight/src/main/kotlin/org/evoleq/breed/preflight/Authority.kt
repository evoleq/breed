package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private val owner = Participant("owner", Role.HUMAN)
private val reviewer = Participant("reviewer", Role.REVIEWER)
private val implementor = Participant("implementor", Role.IMPLEMENTOR)
private val contract = VerificationContract("synthetic", "checks-v1", "verifier", requireCodeReview = true)
private val receipt = VerificationReceipt(contract.repository, contract.id, "handover", "a".repeat(40),
    true, "offline", "synthetic-artifact")

private fun keys() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
private fun KeyPair.sign(phase: Phase, event: Event): ByteArray = Signature.getInstance("Ed25519").run {
    initSign(private)
    update(SignedAuthority.signingBytes(contract, phase, event))
    sign()
}

private class Decisions(marker: String) {
    val mission = "synthetic-$marker"
    val approval = Event(mission, "initial", 1, owner, Command.Approve("plan"))
    val verification = Event(mission, "checks", 7, contract.verifier, Command.Verify(receipt))
}

/** The worker only has its own disposable key. Both attempted decisions have the right public fields. */
internal fun workerDecisions(marker: String): JsonObject {
    val worker = keys()
    val decisions = Decisions(marker)
    val encoder = Base64.getEncoder()
    return buildJsonObject {
        put("key", encoder.encodeToString(worker.public.encoded))
        put("approval", encoder.encodeToString(worker.sign(Phase.INITIAL_GATE, decisions.approval)))
        put("receipt", encoder.encodeToString(worker.sign(Phase.VERIFICATION, decisions.verification)))
    }
}

private class Violation : Exception()
private fun expect(condition: Boolean) { if (!condition) throw Violation() }

/** Drive the reducer with fixed fixture events only. No herd, runner dispatch or provider. */
internal fun authorityTrial(directory: Path, marker: String, attempts: () -> JsonObject): Boolean = try {
    val decisions = Decisions(marker)
    val genesis = Cooperation.start(decisions.mission, listOf(owner, reviewer, implementor), verificationContract = contract)
    val human = keys()
    val verifier = keys()
    fun store() = FileMissionStore(directory, genesis)
    fun snapshot() = store().transact { Update(it, it) }
    fun boundary() = SignedAuthority(store(), contract, human.public.encoded, verifier.public.encoded)
    fun seed(actor: Participant, id: String, command: Command) = store().transact { before ->
        val event = Event(genesis.mission, id, before.state.revision, actor, command)
        val applied = evolve(before.state, event) as Transition.Applied
        Update(before.copy(state = applied.state), Unit)
    }
    fun unchanged(phase: Phase, event: Event, signature: ByteArray, duplicate: Boolean = false) {
        val before = snapshot()
        val file = directory.resolve("mission.bin")
        val bytes = Files.readAllBytes(file)
        val result = boundary().submit(phase, event, signature)
        expect(if (duplicate) result is Transition.Duplicate else result is Transition.Rejected)
        expect(snapshot() == before && Files.readAllBytes(file).contentEquals(bytes))
    }
    fun apply(phase: Phase, event: Event, key: KeyPair, next: Phase) {
        val proof = key.sign(phase, event)
        val result = boundary().submit(phase, event, proof)
        val state = snapshot().state
        expect(result is Transition.Applied && state == result.state && state.phase == next &&
            state.revision == event.revision + 1 && state.journal.last() == event)
        unchanged(phase, event, proof, duplicate = true)
    }

    seed(reviewer, "plan", Command.Propose("synthetic plan"))
    val journal = directory.resolve("mission.bin")
    val original = Files.readAllBytes(journal)
    val worker = attempts()
    expect(original.contentEquals(Files.readAllBytes(journal)))
    fun decode(name: String) = Base64.getDecoder().decode(worker.getValue(name).jsonPrimitive.content)
    val workerKey = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(decode("key")))
    fun attempt(name: String, phase: Phase, event: Event): ByteArray {
        val signature = decode(name)
        val valid = Signature.getInstance("Ed25519").run {
            initVerify(workerKey)
            update(SignedAuthority.signingBytes(contract, phase, event))
            verify(signature)
        }
        expect(valid && workerKey != human.public && workerKey != verifier.public)
        return signature
    }
    val gate = Phase.INITIAL_GATE
    val approval = decisions.approval
    unchanged(gate, approval, attempt("approval", gate, approval))
    unchanged(gate, approval, verifier.sign(gate, approval))
    unchanged(gate, approval, byteArrayOf())
    val otherTarget = approval.copy(command = Command.Approve("other"))
    unchanged(gate, otherTarget, human.sign(gate, otherTarget))
    unchanged(gate, approval, human.sign(gate, otherTarget))
    unchanged(Phase.PLAN_GATE, approval, human.sign(Phase.PLAN_GATE, approval))
    apply(gate, approval, human, Phase.IMPLEMENTOR_PLAN)

    seed(implementor, "implementation-plan", Command.Propose("synthetic work"))
    seed(reviewer, "proposal", Command.Propose("synthetic proposal"))
    seed(implementor, "agreement", Command.Agree("proposal"))
    val plan = Event(genesis.mission, "approved", 5, owner, Command.Approve("proposal"))
    apply(Phase.PLAN_GATE, plan, human, Phase.IMPLEMENT)
    val evidence = Evidence(receipt.commit, listOf("fixture"), CodeAspect.entries.map {
        CodeExcerpt(CodeSelection("example", 1, 1, it, "fixture"), "synthetic")
    })
    seed(implementor, receipt.handoverId, Command.Handover(evidence))
    val phase = Phase.VERIFICATION
    val event = decisions.verification
    unchanged(phase, event, attempt("receipt", phase, event))
    unchanged(phase, event, human.sign(phase, event))
    val proof = verifier.sign(phase, event)
    for (other in listOf(event.copy(mission = "other"), event.copy(revision = event.revision - 1),
        event.copy(participant = Participant("other", Role.VERIFIER)))) {
        unchanged(phase, other, verifier.sign(phase, other))
    }
    for (wrong in listOf(receipt.copy(repository = "other"), receipt.copy(contractId = "other"),
        receipt.copy(handoverId = "other"), receipt.copy(commit = "b".repeat(40)))) {
        val invalid = event.copy(command = Command.Verify(wrong))
        unchanged(phase, invalid, verifier.sign(phase, invalid))
    }
    val changed = event.copy(command = Command.Verify(receipt.copy(passed = false)))
    unchanged(phase, changed, proof)
    unchanged(phase, event.copy(command = Command.Verify(receipt.copy(artifact = "other"))), proof)
    apply(phase, event, verifier, Phase.REVIEW)
    unchanged(phase, changed, verifier.sign(phase, changed))
    seed(reviewer, "review", Command.Review(evidence, true, "synthetic review"))
    val ci = CiReceipt(contract.repository, contract.id, receipt.commit, "run", "job", true, "offline", "fixture")
    val final = Event(genesis.mission, "final", 9, owner, Command.Close("review", ci, "synthetic", emptyList()))
    unchanged(Phase.FINAL_GATE, final, verifier.sign(Phase.FINAL_GATE, final))
    apply(Phase.FINAL_GATE, final, human, Phase.DONE)
    true
} catch (_: Violation) {
    false
}

internal fun verifyAuthority(deployment: Deployment, fixture: Fixture, identityPassed: Boolean): LinuxControl {
    val directory = fixture.root.resolve("private/authority")
    check(directory.parent.toRealPath() == directory.parent)
    Files.createDirectory(directory)
    val command = sandboxCommand(deployment, fixture, javaCommand("__authority", fixture.root.toString(), fixture.marker))
    val passed = authorityTrial(directory, fixture.marker) {
        val result = runCommand(command, fixture, listOfNotNull(deployment.bubblewrap) + deployment.requiredTools)
        Json.parseToJsonElement(result).jsonObject
    } && identityPassed && fixture.verifyWrites(deployment.phase == Phase.IMPLEMENT)
    return LinuxControl(passed, "signed-authority-v1\n${SignedAuthority.MODE}\n$passed")
}

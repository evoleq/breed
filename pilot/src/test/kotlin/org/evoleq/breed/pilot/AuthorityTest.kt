package org.evoleq.breed.pilot

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/** Runs against a private, disposable journal. No executable, agent or repository is configured. */
@OptIn(ExperimentalPathApi::class)
fun main() {
    val directory = Files.createTempDirectory("breed-authority-test-")
    try {
        val file = directory.resolve("mission.properties")
        val keygen = KeyPairGenerator.getInstance("Ed25519")
        val human = keygen.generateKeyPair()
        val verifier = keygen.generateKeyPair()
        fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
        val base = """
            project=example
            model=unused
            mission=portable-test
            runtimeDirectory=state
            verificationContract=checks-v1
            authorityMode=ED25519_V1
            authorityHumanKey=${encode(human.public.encoded)}
        """.trimIndent()
        fun invoke(vararg args: String) = pilot(listOf(file.toString(), *args), emptyMap(), {})
        fun invalid(vararg args: String) {
            val error = runCatching { invoke(*args) }.exceptionOrNull()
            check(error is IllegalArgumentException || error is IllegalStateException)
        }
        Files.writeString(file, base)
        invalid("status")
        Files.writeString(file, "$base\nauthorityVerifierKey=${encode(human.public.encoded)}")
        invalid("status")
        Files.writeString(file, "$base\nauthorityVerifierKey=invalid")
        invalid("status")
        Files.writeString(file, "$base\nauthorityVerifierKey=${encode(verifier.public.encoded)}")
        val config = PilotConfiguration.load(file)
        val genesis = config.initialCooperation()
        val contract = checkNotNull(genesis.verificationContract)
        val store = FileMissionStore(config.runtimeDirectory, genesis)
        fun state() = store.transact { Update(it, it.state) }
        fun seed(role: Role, id: String, command: Command) = store.transact { before ->
            val event = Event(genesis.mission, id, before.state.revision, genesis.participants.getValue(role), command)
            val transition = evolve(before.state, event) as Transition.Applied
            Update(before.copy(state = transition.state), Unit)
        }
        fun sign(key: KeyPair, event: Event, phase: Phase) = Signature.getInstance("Ed25519").run {
            initSign(key.private)
            update(SignedAuthority.signingBytes(contract, phase, event))
            encode(sign())
        }
        fun approve(id: String, target: String) {
            val before = state()
            val event = Event(genesis.mission, id, before.revision, genesis.participants.getValue(Role.HUMAN),
                Command.Approve(target))
            val args = arrayOf("approve", id, target)
            val scope = arrayOf(before.revision.toString(), before.phase.name)
            val proof = sign(human, event, before.phase)
            invalid(*args)
            invalid(*args, *scope, sign(verifier, event, before.phase))
            invalid(*args, *scope, encode(ByteArray(64)))
            invalid(*args, *scope, sign(human, event.copy(id = "changed"), before.phase))
            check(state() == before)
            repeat(2) { invoke(*args, *scope, proof) }
            check(state().revision == before.revision + 1 && state().journal.last() == event)
        }
        seed(Role.REVIEWER, "plan", Command.Propose("fixture"))
        approve("initial", "plan")
        seed(Role.IMPLEMENTOR, "work", Command.Propose("fixture"))
        seed(Role.REVIEWER, "proposal", Command.Propose("fixture"))
        seed(Role.IMPLEMENTOR, "agree", Command.Agree("proposal"))
        approve("permit", "proposal")
        val evidence = Evidence("c".repeat(40), listOf("fixture"), CodeAspect.entries.map {
            CodeExcerpt(CodeSelection("test", 1, 1, it, "fixture"), "example")
        })
        seed(Role.IMPLEMENTOR, "candidate", Command.Handover(evidence))
        val before = state()
        val receipt = VerificationReceipt(contract.repository, contract.id, "candidate", evidence.commit, true,
            "offline", "synthetic-Ä")
        val event = Event(genesis.mission, "test-result", before.revision, contract.verifier, Command.Verify(receipt))
        val args = arrayOf("verification", event.id, receipt.handoverId, receipt.commit, "passed",
            receipt.environment, contract.id, receipt.artifact)
        val scope = arrayOf(before.revision.toString(), before.phase.name)
        val proof = sign(verifier, event, before.phase)
        invalid(*args)
        invalid(*args, *scope, sign(human, event, before.phase))
        invalid(*args, "0", before.phase.name, proof)
        invalid(*args, before.revision.toString(), Phase.REVIEW.name, proof)
        invalid(*args.copyOf().apply { this[4] = "failed" }, *scope, proof)
        invalid(*args.copyOf().apply { this[5] = "other" }, *scope, proof)
        check(state() == before)
        repeat(2) { invoke(*args, *scope, proof) }
        check(state().phase == Phase.REVIEW && state().journal.last() == event && state().revision == before.revision + 1)
        seed(Role.REVIEWER, "review", Command.Review(evidence, true, "fixture"))
        val finalState = state()
        val close = arrayOf("close", "final", "run", "job", "passed", "ci", "zip", "accepted")
        invalid(*close)
        val decision = Command.Close("review", CiReceipt(contract.repository, contract.id, evidence.commit,
            "run", "job", true, "ci", "zip"), "accepted", emptyList())
        val finalEvent = Event(genesis.mission, "final", finalState.revision,
            genesis.participants.getValue(Role.HUMAN), decision)
        val finalScope = arrayOf(finalState.revision.toString(), finalState.phase.name)
        val signature = sign(human, finalEvent, finalState.phase)
        invalid(*close, *finalScope, sign(verifier, finalEvent, finalState.phase))
        invalid(*close, "extra", *finalScope, signature)
        for (index in 2..7) {
            invalid(*close.copyOf().apply { this[index] = if (index == 4) "failed" else "other" },
                *finalScope, signature)
        }
        check(state() == finalState)
        repeat(2) { invoke(*close, *finalScope, signature) }
        check(state().journal.last() == finalEvent && state().revision == finalState.revision + 1)
        check(state().phase == Phase.DONE)
        println("PASS signed Pilot approvals and receipts, separate keys, scope and replay across reopen")
    } finally {
        directory.deleteRecursively()
    }
}

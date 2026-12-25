package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.SignatureException
import java.security.spec.X509EncodedKeySpec

/** The project provisions both public keys independently of submitted events. */
class SignedAuthority(
    private val store: MissionStore,
    private val contract: VerificationContract,
    humanKey: ByteArray,
    verifierKey: ByteArray
) {
    private val human = publicKey(humanKey)
    private val verifier = publicKey(verifierKey)

    init {
        require(human != verifier) { "Human and verifier keys must be distinct" }
    }

    /** Authenticate before entering the transaction. Never substitute the latest revision. */
    fun submit(phase: Phase, input: Event, signature: ByteArray): Transition {
        val denied = Transition.Rejected("Invalid signed decision")
        if (input.messages.isNotEmpty() || signature.size != 64) return denied
        val event = input.copy(messages = emptyList())
        val key = when (event.command) {
            is Command.Approve, is Command.Close -> if (event.participant.role == Role.HUMAN) human else return denied
            is Command.Verify -> if (event.participant == contract.verifier) verifier else return denied
            else -> return denied
        }
        val check = Signature.getInstance("Ed25519")
        check.initVerify(key)
        check.update(signingBytes(contract, phase, event))
        val valid = try { check.verify(signature) } catch (_: SignatureException) { false }
        if (!valid) return denied

        return store.transact { snapshot ->
            val state = snapshot.state
            val result = when {
                state.verificationContract != contract -> denied
                state.journal.any { it.id == event.id } -> evolve(state, event)
                snapshot.claim != null || state.phase != phase -> denied
                else -> evolve(state, event)
            }
            Update(if (result is Transition.Applied) snapshot.copy(state = result.state) else snapshot, result)
        }
    }

    companion object {
        const val MODE = "ED25519_V1"

        private fun publicKey(encoded: ByteArray) = try {
            KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(encoded))
        } catch (_: GeneralSecurityException) {
            throw IllegalArgumentException("Expected an X.509 Ed25519 public key")
        }

        /** Canonical input for external signers. All variable strings are length-prefixed UTF-8. */
        fun signingBytes(contract: VerificationContract, phase: Phase, event: Event): ByteArray {
            require(event.messages.isEmpty())
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                fun text(value: String) {
                    require(value.length <= 10_000)
                    val utf8 = value.encodeToByteArray(throwOnInvalidSequence = true)
                    out.writeInt(utf8.size)
                    out.write(utf8)
                }
                text("breed.signed-decision.$MODE")
                text(contract.repository)
                text(contract.id)
                text(contract.verifierId)
                out.writeBoolean(contract.requireCodeReview)
                text(event.mission)
                text(event.id)
                out.writeLong(event.revision)
                text(phase.name)
                text(event.participant.role.name)
                text(event.participant.id)
                when (val command = event.command) {
                    is Command.Approve -> {
                        text("APPROVE")
                        text(command.targetId)
                    }
                    is Command.Close -> with(command.receipt) {
                        text("CLOSE")
                        text(command.targetId)
                        text(repository)
                        text(contractId)
                        text(commit)
                        text(runId)
                        text(jobId)
                        out.writeBoolean(passed)
                        text(environment)
                        text(artifact)
                        text(command.rationale)
                        out.writeInt(command.followUps.size)
                        command.followUps.forEach(::text)
                    }
                    is Command.Verify -> with(command.receipt) {
                        text("VERIFY")
                        text(repository)
                        text(contractId)
                        text(handoverId)
                        text(commit)
                        out.writeBoolean(passed)
                        text(environment)
                        text(artifact)
                    }
                    else -> throw IllegalArgumentException("Expected approval, closure or verification")
                }
            }
            return bytes.toByteArray()
        }
    }
}

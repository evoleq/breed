package org.evoleq.breed.bridgemcp

@JvmInline
value class BridgeNonce private constructor(val value: String) {
    companion object {
        private val pattern = Regex("[A-Za-z0-9_-]{1,128}")

        fun parse(raw: String): BridgeNonce? =
            raw.takeIf(pattern::matches)?.let(::BridgeNonce)
    }
}

sealed interface BridgePingInput {
    data class Valid(val nonce: BridgeNonce) : BridgePingInput
    data class Invalid(val reason: String) : BridgePingInput

    companion object {
        fun parse(raw: String): BridgePingInput =
            BridgeNonce.parse(raw)?.let(::Valid)
                ?: Invalid("nonce must match [A-Za-z0-9_-]{1,128}")
    }
}

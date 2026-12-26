package org.evoleq.breed.bridgemcp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class BridgePingInputTest {
    @Test
    fun acceptsValidNonce() {
        val input = assertIs<BridgePingInput.Valid>(BridgePingInput.parse("jupiter-ping-1"))
        assertEquals("jupiter-ping-1", input.nonce.value)
    }

    @Test
    fun rejectsInvalidNonce() {
        assertIs<BridgePingInput.Invalid>(BridgePingInput.parse(""))
        assertIs<BridgePingInput.Invalid>(BridgePingInput.parse("contains space"))
        assertIs<BridgePingInput.Invalid>(BridgePingInput.parse("x".repeat(129)))
        assertNull(BridgeNonce.parse("contains space"))
    }
}

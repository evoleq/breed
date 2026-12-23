package org.evoleq.breed.lab.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class MissionStatusCardTest {
    @Test
    fun speakerPrefixIncludesOnlyAnAvailableDisplayName() {
        assertEquals("Reviewer/Alex:", speakerPrefix("Reviewer", "Alex"))
        assertEquals("Reviewer:", speakerPrefix("Reviewer", null))
        assertEquals("Reviewer:", speakerPrefix("Reviewer", "  "))
    }
}

package org.evoleq.breed.lab.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame

class CanonicalPreviewKeyTest {
    private val rows = syntheticRows()
    private val first = rows.first()

    private fun assertKeyFailure(id: String) {
        val scene = assertIs<PreviewCandidate.Accepted>(projectPreview(rows, syntheticGeometry)).projection
        val candidate = projectPreview(rows + first.copy(id = id), syntheticGeometry)
        assertFalse(candidate is PreviewCandidate.Accepted)
        assertFalse(candidate is PreviewCandidate.Unavailable)
        assertSame(scene, retainPreview(scene, candidate))
    }

    @Test fun leadingZeroCannotAliasAnExistingNode() = assertKeyFailure("0" + first.id)
    @Test fun signedLengthIsNotCanonical() = assertKeyFailure("+" + first.id)
    @Test fun missingSeparatorIsReportedWithoutThrowing() = assertKeyFailure("malformed")
    @Test fun overflowingLengthIsReportedWithoutThrowing() = assertKeyFailure("2147483647:xNode:review")
    @Test fun unknownKindIsReportedWithoutThrowing() = assertKeyFailure("1:xUnknown:review")
}

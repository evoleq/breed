package org.evoleq.breed.lab.host

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReplayRequestsTest {
    @Test fun renderedRefreshCannotRestartAReplacementSource() {
        val replay = RefreshFixture()
        val firstA = replay.load("A")
        val b = replay.load("B")

        firstA()
        assertEquals(listOf("A", "B"), replay.loads)

        val secondA = replay.load("A")
        firstA()
        b()
        assertEquals(listOf("A", "B", "A"), replay.loads)

        secondA()
        secondA()
        assertEquals(listOf("A", "B", "A", "A"), replay.loads)
    }

    @Test fun retryIsRevokedBySameSourceReloadClearAndDisposal() {
        val replay = RefreshFixture()
        val loadingRetry = replay.load("A")
        val errorRetry = replay.load("A")

        loadingRetry()
        assertEquals(listOf("A", "A"), replay.loads)
        errorRetry()
        errorRetry()
        assertEquals(listOf("A", "A", "A"), replay.loads)

        val beforeClear = replay.load("A")
        replay.requests.clear()
        beforeClear()
        val beforeDisposal = replay.load("B")
        replay.valid = false
        beforeDisposal()
        assertEquals(listOf("A", "A", "A", "A", "B"), replay.loads)
    }

    private class RefreshFixture {
        var valid = true
        val requests = ReplayRequests { valid }
        val loads = mutableListOf<String>()

        fun load(source: String): () -> Unit {
            val request = requests.begin(source)
            loads += source
            return requests.refreshAction(request) { load(source) }
        }
    }

    @Test fun switchingSourcesAndRefreshingRevokeEarlierCallbacks() {
        val requests = ReplayRequests { true }
        val sourceA = requests.begin("source-a")
        val sourceB = requests.begin("source-b")
        assertFalse(requests.owns(sourceA))
        assertTrue(requests.owns(sourceB))

        val refresh = requests.begin("source-b")
        assertFalse(requests.owns(sourceB))
        assertTrue(requests.owns(refresh))

        requests.clear()
        assertFalse(requests.owns(refresh))
        assertTrue(requests.owns(requests.begin("source-b")))
    }

    @Test fun aHiddenTabKeepsOwnershipUntilItsContentIsInvalid() {
        var contentValid = true
        val requests = ReplayRequests { contentValid }
        val request = requests.begin("source")
        assertTrue(requests.owns(request))
        contentValid = false
        assertFalse(requests.owns(request))
    }
    @Test fun onlyTheOwningSourceCanPublishOrSaveAnEvent() {
        var valid = true
        val requests = ReplayRequests { valid }
        val preferences = mutableMapOf<String, String>()
        val visible = mutableListOf<String>()
        val a = requests.begin("external:2:/a:7:project:sample")
        requests.ifCurrent(a) { preferences[a.eventPreferenceKey] = "shared-event" }

        val b = requests.begin("external:2:/b:7:project:sample")
        requests.ifCurrent(a) { visible += "late success" }
        requests.ifCurrent(a) { visible += "late failure" }
        requests.ifCurrent(a) { preferences[a.eventPreferenceKey] = "stale-event" }
        assertEquals(null, preferences[b.eventPreferenceKey])

        requests.ifCurrent(b) { visible += "current failure" }
        val refresh = requests.begin(b.sourceKey)
        requests.ifCurrent(refresh) {
            visible += "recovered"
            preferences[refresh.eventPreferenceKey] = "shared-event"
        }
        valid = false
        requests.ifCurrent(refresh) { preferences[refresh.eventPreferenceKey] = "disposed-event" }

        assertEquals(listOf("current failure", "recovered"), visible)
        assertEquals(mapOf(a.eventPreferenceKey to "shared-event",
            b.eventPreferenceKey to "shared-event"), preferences)
        assertEquals(2, preferences.size)
        assertFalse(a.eventPreferenceKey.startsWith("breed.replay.event."))
    }
}

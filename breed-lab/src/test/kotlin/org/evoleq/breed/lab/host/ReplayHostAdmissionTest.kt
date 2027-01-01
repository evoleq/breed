package org.evoleq.breed.lab.host

import kotlin.test.*

class ReplayHostAdmissionTest {
    @Test fun hiddenLoadRetainsOwnershipButCapturedActionIsRevoked() {
        val owner = ReplayRequests { true }
        val request = owner.begin("A")
        owner.setActive(true)
        var mutations = 0
        val old = owner.action(owner.interaction(request)) { mutations++ }
        owner.setActive(false)
        owner.ifCurrent(request) { mutations += 10 } // hidden success/failure publication
        old()
        assertEquals(10, mutations)
        owner.setActive(true)
        old()
        assertEquals(10, mutations)
        owner.action(owner.interaction(request)) { mutations++ }()
        assertEquals(11, mutations)
    }
    @Test fun equalReplacementAndDisposalRejectQueuedCallbacksAndLateFailure() {
        val owner = ReplayRequests { true }
        val first = owner.begin("A")
        owner.setActive(true)
        var mutations = 0
        val old = owner.action(owner.interaction(first)) { mutations++ }
        val next = owner.begin("A")
        old()
        owner.ifCurrent(first) { mutations += 100 }
        assertEquals(0, mutations)
        val queued = owner.action(owner.interaction(next)) { mutations++ }
        owner.dispose()
        queued()
        owner.ifCurrent(next) { mutations += 100 }
        assertEquals(0, mutations)
    }
    @Test fun reentrantReplacementRevokesEarlierActionBeforeRecovery() {
        val owner = ReplayRequests { true }
        val first = owner.begin("A")
        owner.setActive(true)
        var mutations = 0
        val old = owner.action(owner.interaction(first)) { mutations++ }
        owner.action(owner.interaction(first)) { owner.begin("B"); old() }()
        assertEquals(0, mutations)
    }
    @Test fun synchronousDisposalOrdersAgainstAdmittedMutation() {
        val owner = ReplayRequests { true }
        val request = owner.begin("A")
        owner.setActive(true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val effects = java.util.Collections.synchronizedList(mutableListOf<String>())
        val queued = owner.action(owner.interaction(request)) { effects += "mutation" }
        val worker = Thread { owner.action(owner.interaction(request)) {
            entered.countDown()
            check(release.await(2, java.util.concurrent.TimeUnit.SECONDS))
            effects += "first"
        }() }
        worker.start()
        assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS))
        val disposal = Thread { owner.dispose(); effects += "disposed" }
        disposal.start()
        release.countDown()
        worker.join(2000); disposal.join(2000)
        queued()
        assertEquals(listOf("first", "disposed"), effects)
    }
    @Test fun observationReplacementAndRemovalNeverReviveCapturedActions() {
        val owner = ReplayRequests { true }
        val request = owner.begin("A")
        owner.setActive(true)
        var effects = 0
        val token = owner.interaction(request)
        val old = owner.action(token) { effects++ }
        owner.nextObservation(token)
        old()
        val fresh = owner.action(owner.interaction(request)) { effects++ }
        fresh()
        owner.setActive(false) // same boundary called synchronously by removal query
        fresh()
        owner.setActive(true)
        fresh()
        assertEquals(1, effects)
    }

}

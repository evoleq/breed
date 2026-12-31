package org.evoleq.breed.lab.ui

import kotlin.test.*

class LocalEditorWindowOwnerTest {
    private class Window : LocalEditorWindow {
        var focuses = 0; var closes = 0
        override fun focus() { focuses++ }
        override fun requestClose() { closes++ }
    }
    @Test fun repeatedOpenUsesOneWindowAndReopenGetsAFreshSession() {
        val starts = mutableListOf<Pair<(LocalEditorWindow) -> Unit, () -> Unit>>()
        val owner = LocalEditorWindowOwner { ready, end -> starts += ready to end }
        owner.open(); owner.open(); assertEquals(1, starts.size)
        val first = Window(); starts[0].first(first); owner.open(); assertEquals(1, first.focuses)
        starts[0].second(); owner.open(); assertEquals(2, starts.size)
        starts[0].second(); owner.open(); assertEquals(2, starts.size, "An obsolete end cannot reopen a newer session")
    }
    @Test fun disposalRejectsNewStartsAndClosesLateWindows() {
        var ready: ((LocalEditorWindow) -> Unit)? = null
        var starts = 0
        val owner = LocalEditorWindowOwner { opened, _ -> starts++; ready = opened }
        owner.open(); owner.dispose(); val late = Window(); ready!!(late)
        assertEquals(1, late.closes); owner.open(); assertEquals(1, starts)
    }
    @Test fun disposalRequestsGracefulCloseOfTheCurrentWindow() {
        val window = Window()
        val owner = LocalEditorWindowOwner { opened, _ -> opened(window) }
        owner.open(); owner.dispose(); owner.dispose()
        assertEquals(1, window.closes)
    }
    @Test fun aFailedLaunchCanBeRetried() {
        var attempts = 0
        val owner = LocalEditorWindowOwner { _, _ -> attempts++; error("launch failure") }
        assertFailsWith<IllegalStateException> { owner.open() }
        assertFailsWith<IllegalStateException> { owner.open() }
        assertEquals(2, attempts)
    }
}

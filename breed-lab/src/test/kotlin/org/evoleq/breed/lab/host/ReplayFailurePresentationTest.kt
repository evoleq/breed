package org.evoleq.breed.lab.host

import java.nio.file.Files
import java.nio.file.Path
import java.lang.reflect.InvocationTargetException
import kotlin.test.*

class ReplayFailurePresentationTest {
    @Test fun replayCatchDoesNotPublishRawExceptionMessages() {
        val source = Files.readString(Path.of("src/main/kotlin/org/evoleq/breed/lab/host/BreedLabToolWindowFactory.kt"))
        assertFalse(source.contains("Replay unavailable: ${'$'}{it.message}"),
            "Replay catch exposes raw messages and gives no detail for empty messages")
        assertTrue(source.contains("reportReplayFailure(it)"), "Replay catch must use the tested presentation boundary")
    }

    private fun report(failure: Throwable, log: (Throwable) -> Unit): String {
        val method = Class.forName("org.evoleq.breed.lab.host.ReplayFailureKt").declaredMethods
            .singleOrNull { it.name == "reportReplayFailure" }
        assertNotNull(method, "Host boundary must log the original failure before presenting it")
        return method.invoke(null, failure, log) as String
    }

    @Test fun diagnosticsLogExactlyTheOriginalFailureAndKeepUiPrivate() {
        val cause = IllegalStateException("synthetic-sensitive-content")
        val failure = InvocationTargetException(InvocationTargetException(cause))
        val logged = mutableListOf<Throwable>()
        val text = report(failure, logged::add)
        assertEquals(1, logged.size)
        assertSame(failure, logged.single())
        assertSame(cause, (failure.targetException as InvocationTargetException).targetException)
        assertEquals("Replay unavailable: IllegalStateException", text)
        assertTrue(text.isNotBlank() && text.length <= 160)
        assertFalse(text.contains("synthetic-sensitive-content"))
        assertFalse(text.contains("at org."))
    }

    @Test fun obsoleteRequestsDoNotLogOrPublishFailures() {
        val requests = ReplayRequests { true }
        val obsolete = requests.begin("old")
        val current = requests.begin("current")
        val failure = InvocationTargetException(IllegalStateException())
        val logged = mutableListOf<Throwable>()
        var text: String? = null
        requests.ifCurrent(obsolete) { text = report(failure, logged::add) }
        assertNull(text)
        assertTrue(logged.isEmpty())
        requests.ifCurrent(current) { text = report(failure, logged::add) }
        assertEquals("Replay unavailable: IllegalStateException", text)
        assertEquals(1, logged.size)
        assertSame(failure, logged.single())
        requests.dispose()
        requests.ifCurrent(current) { report(failure, logged::add) }
        assertEquals(1, logged.size)
    }

    @Test fun wrapperTraversalRetainsEightStepBoundAndHandlesMissingTarget() {
        val cause = IllegalArgumentException("private")
        val eight = (1..8).fold(cause as Throwable) { nested, _ -> InvocationTargetException(nested) }
        assertEquals("Replay unavailable: IllegalArgumentException", replayFailureText(eight))
        assertEquals("Replay unavailable: InvocationTargetException", replayFailureText(InvocationTargetException(eight)))
        assertEquals("Replay unavailable: InvocationTargetException", replayFailureText(InvocationTargetException(null)))
        val cycle = object : InvocationTargetException(null) {
            override fun getTargetException(): Throwable = this
        }
        assertEquals("Replay unavailable: failure", replayFailureText(cycle))
        assertSame(cause, (eight as InvocationTargetException).let { wrapper ->
            (1..8).fold(wrapper as Throwable) { nested, _ -> (nested as InvocationTargetException).targetException }
        })
    }

    @Test fun presentationIsBoundedAndClarifiesReflectionWithoutExposingMessages() {
        // Reflection keeps this regression compilable against the pre-correction candidate.
        val type = runCatching { Class.forName("org.evoleq.breed.lab.host.ReplayFailureKt") }.getOrNull()
        assertNotNull(type, "A separately testable Replay failure presentation boundary is required")
        val method = type.getDeclaredMethod("replayFailureText", Throwable::class.java)
        fun present(error: Throwable) = method.invoke(null, error) as String
        val cause = UnsupportedOperationException("synthetic-sensitive-content".repeat(100))
        val wrapped = InvocationTargetException(cause)
        assertEquals("Replay unavailable: UnsupportedOperationException", present(wrapped))
        assertSame(cause, wrapped.cause)
        assertEquals("Replay unavailable: IllegalStateException", present(IllegalStateException("")))
        assertEquals("Replay unavailable: IllegalStateException", present(IllegalStateException("  ")))
        assertEquals("Replay unavailable: IllegalStateException", present(IllegalStateException()))
        assertEquals("Replay unavailable: failure", present(object : RuntimeException() {}))
        assertTrue(present(wrapped).length <= 160)
        assertFalse(present(wrapped).contains("synthetic-sensitive-content"))
    }
}

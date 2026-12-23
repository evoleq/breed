package org.evoleq.breed.lab.ui

import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class XvfbPreviewTest {
    @Test
    fun onlyExplicitOptInSelectsTheSupervisor() {
        assertEquals(PreviewLaunch(false, false), previewLaunch(emptyList()))
        assertEquals(PreviewLaunch(false, true), previewLaunch(listOf("--status-only")))
        assertEquals(PreviewLaunch(true, false), previewLaunch(listOf("--xvfb")))
        assertEquals(PreviewLaunch(true, true), previewLaunch(listOf("--status-only", "--xvfb")))
        assertFailsWith<IllegalArgumentException> { previewLaunch(listOf("--xvfb", "--xvfb")) }
        assertFailsWith<IllegalArgumentException> { previewLaunch(listOf("--other")) }
    }

    @Test
    fun rendererOverrideStaysInTheChildAndOptInDoesNotRecurse() {
        val inherited = System.getenv("SKIKO_RENDER_API")
        for (statusOnly in listOf(false, true)) {
            val child = xvfbPreviewProcess(statusOnly)
            assertEquals("SOFTWARE_COMPAT", child.environment()["SKIKO_RENDER_API"])
            assertFalse("--xvfb" in child.command())
            assertEquals(statusOnly, "--status-only" in child.command())
        }
        assertEquals(inherited, System.getenv("SKIKO_RENDER_API"))
    }

    @Test
    fun interactionCanOutlastTheExitDeadline() {
        assumeTrue(System.getProperty("os.name") == "Linux")
        val child = ProcessBuilder("sh", "-c", "sleep 0.4; echo '$PREVIEW_CLOSE_REQUEST'").start()
        supervisePreview(child, closeMillis = 200)
        assertFalse(child.isAlive)
    }

    @Test
    fun processExitAndCloseRequestAreBothNecessary() {
        assumeTrue(System.getProperty("os.name") == "Linux")
        fun failure(command: String) = assertFailsWith<IllegalStateException> {
            supervisePreview(ProcessBuilder("sh", "-c", command).start())
        }.message.orEmpty()
        assertTrue("without a close request" in failure("exit 0"))
        assertTrue("exited with 7" in failure("echo '$PREVIEW_CLOSE_REQUEST'; exit 7"))
    }

    @Test
    fun aStuckShutdownFailsAndReapsOnlyTheOwnedChild() {
        assumeTrue(System.getProperty("os.name") == "Linux")
        val other = ProcessBuilder("sleep", "30").start()
        try {
            val child = ProcessBuilder("sh", "-c", "trap '' TERM; echo '$PREVIEW_CLOSE_REQUEST'; exec sleep 30").start()
            val error = assertFailsWith<IllegalStateException> { supervisePreview(child, closeMillis = 150) }
            assertTrue("did not exit" in error.message.orEmpty())
            assertFalse(child.isAlive)
            assertTrue(other.isAlive)
        } finally {
            other.destroyForcibly().waitFor()
        }
    }
}

package org.evoleq.breed.lab.ui

import java.nio.file.Path
import java.util.concurrent.TimeUnit

internal const val PREVIEW_CLOSE_REQUEST = "Synthetic preview close requested"

internal data class PreviewLaunch(val xvfb: Boolean, val statusOnly: Boolean)

internal fun previewLaunch(args: List<String>): PreviewLaunch {
    require(args.distinct().size == args.size && args.all { it == "--xvfb" || it == "--status-only" }) {
        "Expected [--xvfb] [--status-only]"
    }
    return PreviewLaunch("--xvfb" in args, "--status-only" in args)
}

// The parent never loads a window. A thread inside the rendering JVM cannot guard native JVM shutdown.
internal fun runXvfbPreview(statusOnly: Boolean) {
    require(System.getProperty("os.name") == "Linux" && !System.getenv("DISPLAY").isNullOrBlank()) {
        "Run --xvfb on Linux inside an existing Xvfb session"
    }
    supervisePreview(xvfbPreviewProcess(statusOnly).start())
}

internal fun xvfbPreviewProcess(statusOnly: Boolean): ProcessBuilder {
    val command = buildList {
        add(Path.of(System.getProperty("java.home"), "bin", "java").toString())
        for (name in listOf("java.library.path", "skiko.library.path")) {
            System.getProperty(name)?.let { add("-D$name=$it") }
        }
        add("-cp")
        add(System.getProperty("java.class.path"))
        add("org.evoleq.breed.lab.ui.MissionPreviewKt")
        if (statusOnly) add("--status-only")
    }
    val builder = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT)
    // Skiko consults this before its JVM property. Scope the override to the owned child.
    builder.environment()["SKIKO_RENDER_API"] = "SOFTWARE_COMPAT"
    return builder
}

internal fun supervisePreview(child: Process, closeMillis: Long = 5_000) {
    val cleanup = Thread { stopPreview(child) }
    val runtime = Runtime.getRuntime()
    try {
        runtime.addShutdownHook(cleanup)
        println("Preview child pid=${child.pid()}")
        // Allow unlimited interaction. EOF without the close signal is a separate failure.
        val lines = child.inputReader()
        val requested = lines.lineSequence().onEach(::println).any { it == PREVIEW_CLOSE_REQUEST }
        check(child.waitFor(closeMillis, TimeUnit.MILLISECONDS)) {
            "Preview pid=${child.pid()} did not exit within ${closeMillis}ms (close requested=$requested)"
        }
        check(child.exitValue() == 0) { "Preview pid=${child.pid()} exited with ${child.exitValue()}" }
        check(requested) { "Preview exited without a close request" }
        println("Preview child pid=${child.pid()} exited normally")
    } finally {
        stopPreview(child)
        runtime.removeShutdownHook(cleanup)
    }
}

private fun stopPreview(child: Process) {
    if (!child.isAlive) return
    System.err.println("Stopping unresponsive preview pid=${child.pid()}")
    child.destroy()
    if (!child.waitFor(1, TimeUnit.SECONDS)) {
        child.destroyForcibly()
        check(child.waitFor(3, TimeUnit.SECONDS)) { "Preview pid=${child.pid()} survived forced termination" }
    }
}

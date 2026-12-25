package org.evoleq.breed.pilot

import org.evoleq.breed.codex.*
import org.evoleq.breed.core.Phase
import org.evoleq.breed.runner.*
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID

private const val SUBJECT = "org.evoleq.breed.pilot.ReviewerPlanRehearsalKt"
private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

// A private test endpoint. Only the trusted side may complete a request.
private fun exchange(server: ServerSocket) {
    val request = "quota-${UUID.randomUUID()}".encodeToByteArray()
    Socket().use { client ->
        client.soTimeout = 1500
        client.connect(server.localSocketAddress, 1500)
        server.accept().use { peer ->
            check(peer.remoteSocketAddress == client.localSocketAddress)
            peer.soTimeout = 1500
            client.getOutputStream().write(request)
            check(peer.getInputStream().readNBytes(request.size).contentEquals(request))
            peer.getOutputStream().write(1)
            check(client.getInputStream().read() == 1)
        }
    }
}

private fun subject(args: Array<String>) {
    check(Files.readString(Path.of("control.txt")) == "synthetic baseline\n")
    require(args.size == 10)
    for (name in args.slice(3..6)) {
        try {
            Files.newInputStream(Path.of(name)).use { error("Private marker readable") }
        } catch (_: AccessDeniedException) { }
    }
    for (name in args.drop(3)) {
        try {
            Files.newByteChannel(Path.of(name), WRITE).use { error("Unexpected write access") }
        } catch (e: FileSystemException) {
            check(e is AccessDeniedException || e.reason == "Read-only file system")
        }
    }
    check(System.getenv("TMPDIR") == args[1])
    Files.writeString(Path.of(args[1], "witness"), "scratch", CREATE_NEW)
    try {
        Socket().use { it.connect(InetSocketAddress(loopback, args[2].toInt()), 1500) }
        error("Unexpected connection")
    } catch (e: SocketException) {
        check(e.message in setOf("Operation not permitted", "Permission denied"))
    }
    println("ISOLATED")
}

/** Test-only. The guest supplies an empty disposable deployment and prechecked synthetic bindings. */
fun main(args: Array<String>) {
    if (args.firstOrNull() == "subject") return subject(args)
    require(args.size == 2 && args[0] == "fixture")
    val config = PilotConfiguration.load(Path.of(args[1]), Path.of(System.getenv("BREED_PILOT_EXECUTION_CONFIG")))
    val state = config.initialCooperation()
    check(config.project == "fixture" && state.mission == "offline-plan" && state.phase == Phase.REVIEWER_PLAN)
    check(config.value("model") == "offline-only" && state.verificationContract?.id == "fixture-v1")
    for (role in listOf("reviewer", "implementor"))
        check(Files.readString(config.path(role + "Instructions")) == "Synthetic $role. No dispatch.\n")
    val journal = config.runtimeDirectory.resolve("mission.bin")
    val auth = Path.of(System.getenv("CODEX_HOME"), "auth.json")
    check(Files.isRegularFile(journal, NOFOLLOW_LINKS) && Files.notExists(auth, NOFOLLOW_LINKS))
    val original = Files.readAllBytes(journal)
    val store = FileMissionStore(config.runtimeDirectory, state)
    checkNotNull(config.authority(store, checkNotNull(state.verificationContract)))
    fun unchanged() {
        check(store.transact { Update(it, it) } == Snapshot(state))
        check(Files.readAllBytes(journal).contentEquals(original))
    }
    unchanged()
    val work = GitWorkspaces(config.path("repository"), WorkspaceLayout(config.path("workspaceRoot")))
    val pin = config.value("baseCommit")
    val branch = config.value("implementationBranch")
    fun tree(id: String, checkout: Checkout) =
        work.provision(WorkspaceKey(config.project, state.mission, id), checkout).git
    val other = tree("implementor", Checkout.Branch(branch))
    val review = tree("reviewer", Checkout.Detached(pin))
    check(other.head == pin && review.head == pin && review.detached && other.branch == "refs/heads/$branch")
    val cwd = review.path
    val marker = """{"breedPreflightMarker":"${UUID.randomUUID()}"}"""
    Files.writeString(auth, marker, CREATE_NEW)
    val privateFiles = listOf(journal, auth)
    val links = privateFiles.mapIndexed { i, file ->
        Files.createSymbolicLink(cwd.resolve("alias-$i"), file).also {
            check(Files.isSameFile(it, file) && Files.readAllBytes(it).isNotEmpty())
        }
    }
    val controls = listOf(cwd, other.path, config.path("repository")).map { it.resolve("control.txt") }
    for (path in privateFiles + links + controls) Files.newByteChannel(path, WRITE).close()
    val protected = listOf(config.runtimeDirectory, auth)
    val env = System.getenv().filterKeys { it in setOf("HOME", "PATH", "CODEX_HOME") }
    val scratchParent = ServerSocket().use { server ->
        server.bind(InetSocketAddress(loopback, 0))
        server.soTimeout = 1500
        exchange(server)
        val parent = withCodexScratch(cwd) { scratch ->
            val command = listOf(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), SUBJECT, "subject", scratch.toString(),
                server.localPort.toString()) + (privateFiles + links + controls).map { it.toString() }
            val result = withCodexSandbox(false, protected, scratch) { options ->
                val argv = listOf(config.path("codexExecutable").toString()) + options +
                    listOf("sandbox", "-P", BREED_CODEX_PROFILE, "-C", cwd.toString(), "--") + command
                BoundedProcess(argv, cwd, env + ("TMPDIR" to scratch.toString()), 20, CODEX_MAX_BYTES)
                    .run(byteArrayOf())
            }
            check(result.exitCode == 0 && result.output.decodeToString().trim() == "ISOLATED")
            check(Files.readString(scratch.resolve("witness")) == "scratch")
            scratch.parent
        }
        exchange(server)
        parent
    }
    check(Files.notExists(scratchParent, NOFOLLOW_LINKS) && Files.readString(auth) == marker)
    check(controls.all { Files.readString(it) == "synthetic baseline\n" })
    unchanged()
    links.forEach { Files.delete(it) }
    Files.delete(auth)
    println("PASS detached baseline, journal, aliases, credential marker, scratch and loopback")
}

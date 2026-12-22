package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.Transition
import org.evoleq.breed.core.VerificationContract
import org.evoleq.breed.runner.FileMissionStore
import org.evoleq.breed.runner.Herd
import org.evoleq.breed.runner.OutputKind
import org.evoleq.breed.runner.Snapshot
import org.evoleq.breed.runner.Runner
import org.evoleq.breed.runner.decodeMissionSnapshot
import org.evoleq.breed.runner.output
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.StandardOpenOption.READ
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.channels.Channels
import java.util.Properties
import java.util.UUID

internal data class LocalMission(
    val id: String,
    val config: Path,
    val phase: Phase?,
    val revision: Long?,
    val next: String,
    val approvalTarget: String? = null,
    val history: List<String> = emptyList(),
    val error: String? = null
)

/** Local operator boundary. Reading a mission never dispatches an agent. */
internal class LocalMissions(
    projectDirectory: Path,
    private val onContentOpen: (Path) -> Unit = {}
) {
    private val project = projectDirectory.toRealPath()
    private val directory = project.resolve(".breed-operator")
    private val owner = Participant("owner", Role.HUMAN)

    fun list(): List<LocalMission> {
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) return emptyList()
        return Files.list(directory).use { entries ->
            entries.filter { Files.isDirectory(it, NOFOLLOW_LINKS) }
                .limit(101).toList().also { require(it.size <= 100) { "Too many local missions" } }
                .map { folder ->
                    val config = folder.resolve("pilot.properties")
                    runCatching { inspect(config) }.getOrElse { error ->
                        LocalMission(folder.fileName.toString(), config, null, null, "",
                            error = error.message ?: error.javaClass.simpleName)
                    }
                }.sortedBy { it.id }
        }
    }

    fun approve(card: LocalMission): String {
        require(card.phase in setOf(Phase.INITIAL_GATE, Phase.PLAN_GATE)) { "This phase has no simple approval" }
        val target = requireNotNull(card.approvalTarget) { "Approval target missing" }
        val revision = requireNotNull(card.revision)
        val (genesis, runtime) = resolve(card.config)
        val mission = genesis.mission
        val runner = Runner(FileMissionStore(runtime, genesis), Herd())
        val current = runner.output()
        require(current.revision == revision && current.phase == card.phase &&
            current.next.kind == OutputKind.APPROVAL_REQUIRED && current.next.targetId == target &&
            current.next.text.length <= 20_000) { "Mission changed; refresh before approving" }
        return when (val result = runner.human(Event(mission, UUID.randomUUID().toString(), revision,
            owner, Command.Approve(target)))) {
            is Transition.Applied -> "Approval recorded at revision ${result.state.revision}"
            is Transition.Rejected -> "Approval rejected: ${result.reason}"
            is Transition.Duplicate -> "Approval already recorded; refresh"
        }
    }

    private fun inspect(config: Path): LocalMission {
        val snapshot = capture(config.parent, config.parent.fileName.toString(), externalProjectId = null, ::decodeMissionSnapshot)
        val output = snapshot.output()
        val simpleGate = output.phase in setOf(Phase.INITIAL_GATE, Phase.PLAN_GATE) &&
            output.next.kind == OutputKind.APPROVAL_REQUIRED && output.next.text.length <= 20_000
        return LocalMission(snapshot.state.mission, config, output.phase, output.revision,
            if (output.next.text.length <= 20_000) output.next.text else
                "Plan exceeds the UI review limit. Use the pilot CLI to inspect and decide.",
            if (simpleGate) output.next.targetId else null,
            output.notices.takeLast(10).map { "${it.kind}: ${it.text.take(300)}" })
    }

    fun loadExternal(folder: Path, authorizedProject: Path, projectId: String, missionId: String): Snapshot {
        return captureExternal(folder, authorizedProject, projectId, missionId, ::decodeMissionSnapshot)
    }

    fun replayExternal(folder: Path, authorizedProject: Path, projectId: String, missionId: String): ReplayProjection =
        captureExternal(folder, authorizedProject, projectId, missionId, ::projectReplay)

    fun replayLocal(card: LocalMission): ReplayProjection {
        require(card.config.parent.parent == directory && card.config.fileName.toString() == "pilot.properties")
        return capture(card.config.parent, card.id, null, ::projectReplay)
    }

    private fun <T> captureExternal(
        folder: Path, authorizedProject: Path, projectId: String, missionId: String,
        decode: (InputStream, Cooperation) -> T
    ): T {
        require(authorizedProject == project && projectId.isNotBlank() && missionId.isNotBlank()) {
            "Missing authorization for this project"
        }
        val source = folder.toAbsolutePath().normalize()
        require(!source.startsWith(directory) && missionId !in localMissionNames(directory)) {
            "External source conflicts with a project-local mission"
        }
        return capture(source, missionId, projectId, decode)
    }

    private fun <T> capture(
        folder: Path, missionId: String, externalProjectId: String?,
        decode: (InputStream, Cooperation) -> T
    ): T {
        val configPath = Path.of("pilot.properties")
        val config = captureFile(folder.resolve(configPath), 64 * 1024)
        val settings = Properties().apply { config.bytes.inputStream().reader().use(::load) }
        fun value(key: String) = requireNotNull(settings.getProperty(key)?.takeIf(String::isNotBlank)) {
            "Missing mission setting: $key"
        }
        require(value("mission") == missionId) { "Different mission" }
        val projectId = value("project")
        if (externalProjectId == null) {
            require(folder.resolve(value("repository")).normalize() == project) { "Different repository" }
        } else {
            require(projectId == externalProjectId) { "Different project identity" }
        }
        val journalPath = folder.resolve("runtime").resolve("mission.bin")
        val journal = captureFile(journalPath, 64 * 1024 * 1024)
        val genesis = genesis(missionId, projectId, value("verificationContract"))
        val result = decode(journal.bytes.inputStream(), genesis)
        require(journal.matches(captureFile(journalPath, journal.bytes.size)) &&
            config.matches(captureFile(folder.resolve(configPath), config.bytes.size))) { "Mission source changed" }
        return result
    }

    private fun captureFile(source: Path, limit: Int): CapturedFile =
        captureFile(source, limit, onContentOpen)

    private fun genesis(mission: String, projectId: String, contract: String) =
        Cooperation.start(mission, listOf(owner,
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract(projectId, contract,
                verifierId = "verifier", requireCodeReview = true))

    private fun resolve(config: Path): Pair<Cooperation, Path> {
        require(Files.isRegularFile(config, NOFOLLOW_LINKS)) { "Missing mission configuration" }
        val folder = config.parent.toRealPath()
        require(folder.parent == directory.toRealPath()) { "Mission outside project" }
        val settings = Properties().apply { Files.newBufferedReader(config).use(::load) }
        fun value(key: String) = requireNotNull(settings.getProperty(key)?.takeIf(String::isNotBlank)) {
            "Missing mission setting: $key"
        }
        val mission = value("mission")
        require(mission == folder.fileName.toString()) { "Mission ID and folder differ" }
        val repository = folder.resolve(value("repository"))
        val declaredProject = repository.toRealPath()
        require(declaredProject == project) { "Different repository" }
        require(value("runtimeDirectory") == "runtime") { "Approval requires the catalog runtime layout" }
        val runtime = folder.resolve("runtime")
        require(Files.isDirectory(runtime, NOFOLLOW_LINKS) &&
            Files.isRegularFile(runtime.resolve("mission.bin"), NOFOLLOW_LINKS) &&
            !Files.isSymbolicLink(runtime.resolve("mission.lock"))) { "Missing or unsafe mission state" }
        return genesis(mission, value("project"), value("verificationContract")) to runtime
    }
}

/** External authorization needs directory eligibility only. */
private fun localMissionNames(catalog: Path): Set<String> {
    val path = localCapturePath(catalog)
    val components = path.toList()
    fun names(parent: SecureDirectoryStream<Path>, index: Int): Set<String> {
        val name = components[index]
        val view = parent.getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
        val before = try {
            view.readAttributes()
        } catch (missing: NoSuchFileException) {
            if (index == components.lastIndex) return emptySet()
            throw missing
        }
        require(before.isDirectory) { "Invalid local mission catalog path" }
        val key = requireNotNull(before.fileKey()) { "Local mission catalog identity unavailable" }
        val result = parent.newDirectoryStream(name, NOFOLLOW_LINKS).use { directory ->
            if (index < components.lastIndex) {
                names(directory, index + 1)
            } else {
                buildSet {
                    for (entry in directory) {
                        val entryName = entry.fileName
                        val attributes = directory.getFileAttributeView(
                            entryName, BasicFileAttributeView::class.java, NOFOLLOW_LINKS
                        ).readAttributes()
                        if (attributes.isDirectory) add(entryName.toString())
                        require(size <= 100) { "Too many local missions" }
                    }
                }
            }
        }
        require(view.readAttributes().fileKey() == key) { "Local mission catalog changed" }
        return result
    }
    return Files.newDirectoryStream(path.root).use {
        require(it is SecureDirectoryStream<Path>) { "Secure local mission catalog access unavailable" }
        names(it, 0)
    }
}

private data class CapturedFile(val identities: List<Any>, val bytes: ByteArray) {
    fun matches(other: CapturedFile) = identities == other.identities && bytes.contentEquals(other.bytes)
}

/**
 * IDEA's boot provider wraps secure directory streams in ordinary streams.
 * Adapt only the known local routing wrappers, without a plugin linkage to
 * boot classes. A changed provider API fails the capture before any file open.
 */
private fun localCapturePath(source: Path): Path {
    val prefix = "com.intellij.platform.core.nio.fs."
    val type = source.javaClass
    val routed = if (type.name == prefix + "CorePath") {
        val routing = source.fileSystem
        require(routing.javaClass.name == prefix + "CoreRoutingFileSystem")
        require(routing.javaClass.getMethod("isMountedFSPath", type).invoke(routing, source) == false) {
            "Mission source is not local"
        }
        type.getMethod("getDelegate").invoke(source) as Path
    } else source
    val fileSystem = routed.fileSystem
    val fileSystemType = fileSystem.javaClass
    if (fileSystemType.name != prefix + "MultiRoutingFileSystem") return routed

    val provider = fileSystem.provider()
    val path = provider.javaClass.getMethod("toDelegatePath", Path::class.java).invoke(provider, routed) as Path
    require(path.fileSystem === fileSystemType.getMethod("getDelegate").invoke(fileSystem)) {
        "Mission source is not local"
    }
    return path
}

/** Resolve every component relative to an open directory, rejecting links at every step. */
private fun captureFile(source: Path, limit: Int, onContentOpen: (Path) -> Unit): CapturedFile {
    val path = localCapturePath(source)
    val components = path.toList()
    fun read(directory: SecureDirectoryStream<Path>, index: Int, identities: List<Any>): CapturedFile {
        val name = components[index]
        val view = directory.getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
        val before = view.readAttributes()
        val key = requireNotNull(before.fileKey()) { "Mission source identity unavailable" }
        val result = if (index == components.lastIndex) {
            require(before.isRegularFile && before.size() <= limit) { "Invalid mission source file" }
            val bytes = directory.newByteChannel(name, setOf(READ, NOFOLLOW_LINKS)).use {
                onContentOpen(source)
                Channels.newInputStream(it).readNBytes(limit + 1)
            }
            require(bytes.size.toLong() == before.size()) { "Mission source size changed" }
            CapturedFile(identities + listOf(key, before.lastModifiedTime()), bytes)
        } else {
            require(before.isDirectory) { "Invalid mission source directory" }
            directory.newDirectoryStream(name, NOFOLLOW_LINKS).use { read(it, index + 1, identities + key) }
        }
        val after = view.readAttributes()
        require(after.fileKey() == key && (before.isDirectory ||
            (after.size() == before.size() && after.lastModifiedTime() == before.lastModifiedTime()))) {
            "Mission source changed while reading"
        }
        return result
    }
    return Files.newDirectoryStream(path.root).use {
        require(it is SecureDirectoryStream<Path>) { "Secure mission source access unavailable" }
        read(it, 0, emptyList())
    }
}

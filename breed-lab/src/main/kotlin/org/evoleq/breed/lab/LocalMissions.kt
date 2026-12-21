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
import org.evoleq.breed.runner.Runner
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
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
internal class LocalMissions(projectDirectory: Path) {
    private val project = projectDirectory.toRealPath()
    private val directory = project.resolve(".breed-operator")
    private val owner = Participant("owner", Role.HUMAN)

    fun list(): List<LocalMission> {
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) return emptyList()
        return Files.list(directory).use { entries ->
            entries.filter { Files.isDirectory(it, NOFOLLOW_LINKS) }
                .limit(101).toList().also { require(it.size <= 100) { "Too many local missions" } }
                .mapNotNull { folder ->
                    val config = folder.resolve("pilot.properties")
                    if (!Files.isRegularFile(config, NOFOLLOW_LINKS)) null
                    else runCatching { inspect(config) }.getOrElse { error ->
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
        val (mission, runner) = open(card.config)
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
        val (mission, runner) = open(config)
        val output = runner.output()
        val simpleGate = output.phase in setOf(Phase.INITIAL_GATE, Phase.PLAN_GATE) &&
            output.next.kind == OutputKind.APPROVAL_REQUIRED && output.next.text.length <= 20_000
        return LocalMission(mission, config, output.phase, output.revision,
            if (output.next.text.length <= 20_000) output.next.text else
                "Plan exceeds the UI review limit. Use the pilot CLI to inspect and decide.",
            if (simpleGate) output.next.targetId else null,
            output.notices.takeLast(10).map { "${it.kind}: ${it.text.take(300)}" })
    }

    private fun open(config: Path): Pair<String, Runner> {
        require(Files.isRegularFile(config, NOFOLLOW_LINKS)) { "Missing mission configuration" }
        val folder = config.parent.toRealPath()
        require(folder.parent == directory.toRealPath()) { "Mission outside project" }
        val settings = Properties().apply { Files.newBufferedReader(config).use(::load) }
        fun value(key: String) = requireNotNull(settings.getProperty(key)?.takeIf(String::isNotBlank)) {
            "Missing mission setting: $key"
        }
        val mission = value("mission")
        require(mission == folder.fileName.toString()) { "Mission ID and folder differ" }
        require(folder.resolve(value("repository")).toRealPath() == project) { "Different repository" }
        val runtimeSetting = Path.of(value("runtimeDirectory"))
        require(!runtimeSetting.isAbsolute && runtimeSetting.normalize() == runtimeSetting) { "Unsafe runtime path" }
        val runtime = folder.resolve(runtimeSetting).normalize().toRealPath()
        require(runtime.startsWith(folder) && Files.isDirectory(runtime, NOFOLLOW_LINKS) &&
            Files.isRegularFile(runtime.resolve("mission.bin"), NOFOLLOW_LINKS) &&
            !Files.isSymbolicLink(runtime.resolve("mission.lock"))) { "Missing or unsafe mission state" }
        val genesis = Cooperation.start(mission, listOf(owner,
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract(value("project"), value("verificationContract"),
                verifierId = "verifier", requireCodeReview = true))
        return mission to Runner(FileMissionStore(runtime, genesis), Herd())
    }
}

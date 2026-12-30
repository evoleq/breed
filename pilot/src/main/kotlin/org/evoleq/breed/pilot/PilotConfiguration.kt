package org.evoleq.breed.pilot

import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.VerificationContract
import org.evoleq.breed.versions.*
import org.evoleq.breed.runner.MissionStore
import org.evoleq.breed.runner.SignedAuthority
import java.util.Base64
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

class PilotConfiguration private constructor(private val directory: Path, private val settings: Properties, private val retainedInstructions: Map<String, ByteArray> = emptyMap(),
    private val retainedTools: Map<String, String> = emptyMap(), internal val sourceFiles: List<Path> = emptyList()) {
    val project: String get() = value("project")
    val runtimeDirectory: Path get() = path("runtimeDirectory")

    fun initialCooperation(): Cooperation = Cooperation.start(
        value("mission"),
        listOf(
            Participant("owner", Role.HUMAN),
            Participant("reviewer", Role.REVIEWER),
            Participant("implementor", Role.IMPLEMENTOR)
        ),
        verificationContract = VerificationContract(project, value("verificationContract"),
            verifierId = "verifier", requireCodeReview = true)
    )

    internal fun authority(store: MissionStore, contract: VerificationContract): SignedAuthority? {
        val keys = setOf("authorityMode", "authorityHumanKey", "authorityVerifierKey")
        val supplied = settings.stringPropertyNames().filter { it.startsWith("authority") }.toSet()
        if (supplied.isEmpty()) return null
        require(supplied == keys && value("authorityMode") == SignedAuthority.MODE) {
            "Expected signed authority mode and two public keys"
        }
        fun key(name: String) = Base64.getDecoder().decode(value(name))
        return SignedAuthority(store, contract, key("authorityHumanKey"), key("authorityVerifierKey"))
    }

    internal fun optional(key: String): String? = settings.getProperty(key)?.takeIf(String::isNotBlank)

    /** A misspelled or empty setting is an error. It must not select a shared model or remove a limit. */
    internal fun checkSettings(role: String) {
        val keys = settings.stringPropertyNames().sorted()
        val unknown = keys - executionKeys - missionKeys - managedKeys
        require(unknown.isEmpty()) { "Unsupported pilot settings: ${unknown.joinToString()}" }
        for (key in keys.filter { it.startsWith(role) }) require(optional(key) != null) { "Empty role setting: $key" }
    }

    internal fun value(key: String): String = requireNotNull(optional(key)) {
        "Missing pilot setting: $key"
    }

    internal fun path(key: String): Path = directory.resolve(value(key)).normalize()

    internal val managed: Boolean get() = optional("managedControlRoot") != null
    internal fun instructions(key: String): String = retainedInstructions[key]?.toString(Charsets.UTF_8)
        ?: Files.readString(path(key))
    internal fun managedTool(provider: Provider): String {
        val expected = requireNotNull(retainedTools[provider.executableKey]) { "Unbound executable" }
        managedRequire(managedHash(ManagedFiles.source(path(provider.executableKey), MANAGED_OBJECT_BYTES)) == expected, ManagedCode.DENIED)
        return expected
    }
    internal fun managedInstruction(role: String): String = managedHash(requireNotNull(retainedInstructions["${role}Instructions"]))
    internal fun freezeManaged(): ByteArray {
        val fixed = settings.stringPropertyNames().filter { it !in dynamicKeys && it != "managedRelease" }.sorted()
        require((fixed - executionKeys - missionKeys - managedKeys).isEmpty()) { "Unsupported managed setting" }
        val normalized = fixed.associateWith { key -> if (key in executionPaths + setOf("runtimeDirectory") + managedPaths) path(key).toString() else value(key) }
        val instructions = listOf("reviewerInstructions", "implementorInstructions").associateWith { key ->
            retainedInstructions[key] ?: ManagedFiles.source(path(key), 196_608)
        }
        val tools = Provider.entries.filter { optional(it.executableKey) != null }.associate { provider ->
            provider.executableKey to (retainedTools[provider.executableKey] ?: managedHash(ManagedFiles.source(path(provider.executableKey), MANAGED_OBJECT_BYTES)))
        }
        return ManagedFiles.encode("breed-pilot-fixed-profile-1", MANAGED_PROFILE_BYTES) { out ->
            out.writeInt(normalized.size); normalized.forEach { (k, v) -> out.writeUTF(k); out.writeUTF(v) }
            instructions.forEach { (k, v) -> out.writeUTF(k); out.writeInt(v.size); out.write(v) }
            out.writeInt(tools.size); tools.toSortedMap().forEach { (k, v) -> out.writeUTF(k); out.writeUTF(v) }
            out.writeInt(sourceFiles.size); sourceFiles.forEach { out.writeUTF(it.toString()) }
        }
    }
    internal fun withChoices(caller: PilotConfiguration): PilotConfiguration {
        val copy = Properties().apply { putAll(settings) }
        for (key in dynamicKeys) { copy.remove(key); caller.optional(key)?.let { copy.setProperty(key, it) } }
        return PilotConfiguration(directory, copy, retainedInstructions, retainedTools, sourceFiles)
    }
    companion object {
        internal val managedPaths = setOf("managedControlRoot", "managedMissionRoot", "managedCatalogRoot", "managedArchiveConfig")
        internal val managedKeys = managedPaths + setOf("managedControlId", "managedMissionRootId", "managedMissionId", "managedCatalogId", "managedApprovedReleases", "managedRelease", "managedArchive", "managedLocalPersistentConfirmed")
        private val dynamicKeys = setOf("provider", "model", "effort", "reviewerProvider", "reviewerModel", "reviewerEffort", "implementorProvider", "implementorModel", "implementorEffort", "changeReason")
        internal fun fromManaged(bytes: ByteArray): PilotConfiguration = ManagedFiles.decode(bytes, "breed-pilot-fixed-profile-1", MANAGED_PROFILE_BYTES) { i ->
            val count = i.readInt(); managedRequire(count in 1..128)
            val settings = Properties(); repeat(count) { val key = i.readUTF(); managedRequire(!settings.containsKey(key)); settings.setProperty(key, i.readUTF()) }
            val instructions = linkedMapOf<String, ByteArray>()
            repeat(2) { val key = i.readUTF(); managedRequire(key in setOf("reviewerInstructions", "implementorInstructions") && key !in instructions)
                val n = i.readInt(); managedRequire(n in 0..196_608 && n <= i.available())
                instructions[key] = ByteArray(n).also(i::readFully)
            }
            val size = i.readInt(); managedRequire(size in 1..3)
            val tools = linkedMapOf<String, String>(); repeat(size) { val key = i.readUTF(); managedRequire(key in Provider.entries.map { it.executableKey } && key !in tools); tools[key] = i.readUTF() }
            val sources = i.readInt(); managedRequire(sources in 1..2)
            val sourceFiles = List(sources) { Path.of(i.readUTF()).also { p -> managedRequire(p.isAbsolute && p == p.normalize()) } }
            PilotConfiguration(Path.of("/"), settings, instructions, tools, sourceFiles)
        }

        private val executionPaths = setOf(
            "repository", "workspaceRoot", "codexExecutable", "claudeExecutable", "copilotExecutable",
            "reviewerInstructions", "implementorInstructions"
        )
        private val executionKeys = executionPaths + setOf(
            "baseCommit", "implementationBranch", "provider", "model", "effort",
            "reviewerProvider", "reviewerModel", "reviewerEffort",
            "implementorProvider", "implementorModel", "implementorEffort", "changeReason"
        )

        /** Only the mission file may set these. */
        private val missionKeys = setOf(
            "project", "mission", "runtimeDirectory", "verificationContract",
            "authorityMode", "authorityHumanKey", "authorityVerifierKey", "reviewerLimit", "implementorLimit"
        ) + Provider.entries.map { "${it.id}Models" }

        fun load(file: Path, executionFile: Path? = null): PilotConfiguration {
            val config = file.toAbsolutePath().normalize()
            val settings = read(config)
            if (executionFile != null) {
                val execution = config.parent.resolve(executionFile).normalize()
                val overrides = read(execution)
                val keys = overrides.stringPropertyNames()
                val unknownKeys = keys - executionKeys
                require(unknownKeys.isEmpty()) {
                    "Unsupported execution settings: ${unknownKeys.sorted().joinToString()}"
                }
                for (key in keys) {
                    val value = overrides.getProperty(key)
                    require(value.isNotBlank()) { "Empty execution setting: $key" }
                    val resolved = if (key in executionPaths) execution.parent.resolve(value).normalize().toString()
                        else value
                    settings.setProperty(key, resolved)
                }
            }
            return PilotConfiguration(config.parent, settings, sourceFiles = listOfNotNull(config, executionFile?.let { config.parent.resolve(it).normalize() }))
        }

        private fun read(path: Path): Properties = Properties().apply {
            Files.newBufferedReader(path).use(::load)
        }
    }
}

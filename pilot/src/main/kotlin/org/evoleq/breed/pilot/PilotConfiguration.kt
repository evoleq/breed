package org.evoleq.breed.pilot

import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.VerificationContract
import org.evoleq.breed.runner.MissionStore
import org.evoleq.breed.runner.SignedAuthority
import java.util.Base64
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

class PilotConfiguration private constructor(private val directory: Path, private val settings: Properties) {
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
        val unknown = keys - executionKeys - missionKeys
        require(unknown.isEmpty()) { "Unsupported pilot settings: ${unknown.joinToString()}" }
        for (key in keys.filter { it.startsWith(role) }) require(optional(key) != null) { "Empty role setting: $key" }
    }

    internal fun value(key: String): String = requireNotNull(optional(key)) {
        "Missing pilot setting: $key"
    }

    internal fun path(key: String): Path = directory.resolve(value(key)).normalize()

    companion object {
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
            return PilotConfiguration(config.parent, settings)
        }

        private fun read(path: Path): Properties = Properties().apply {
            Files.newBufferedReader(path).use(::load)
        }
    }
}

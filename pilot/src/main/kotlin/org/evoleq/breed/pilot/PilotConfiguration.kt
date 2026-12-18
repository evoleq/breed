package org.evoleq.breed.pilot

import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.VerificationContract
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

    internal fun value(key: String): String = requireNotNull(settings.getProperty(key)?.takeIf(String::isNotBlank)) {
        "Missing pilot setting: $key"
    }

    internal fun path(key: String): Path = directory.resolve(value(key)).normalize()

    companion object {
        private val executionPaths = setOf(
            "repository", "workspaceRoot", "codexExecutable", "reviewerInstructions", "implementorInstructions"
        )
        private val executionKeys = executionPaths + setOf("baseCommit", "implementationBranch", "model")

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

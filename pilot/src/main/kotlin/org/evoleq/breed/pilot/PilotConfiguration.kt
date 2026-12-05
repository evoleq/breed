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
        fun load(file: Path): PilotConfiguration {
            val config = file.toAbsolutePath().normalize()
            val settings = Properties().apply { Files.newBufferedReader(config).use(::load) }
            return PilotConfiguration(config.parent, settings)
        }
    }
}

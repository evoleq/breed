package org.evoleq.breed.preflight

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest
import java.util.HexFormat

internal data class LinuxControl(val passed: Boolean, val settings: String)

internal enum class LinuxMode(val option: String, val argumentCount: Int) {
    STORAGE("--verify-linux-storage", 6),
    RUNTIME("--verify-linux-runtime", 8),
    WORKSPACE("--verify-linux-workspace", 8),
    CONNECTIVITY("--verify-linux-connectivity", 9),
    LIMITS("--verify-linux-limits", 10),
    AUTHORITY("--verify-linux-authority", 11),
    FAILURE_HANDLING("--verify-linux-failure-handling", 12);

    val authority get() = this == AUTHORITY || this == FAILURE_HANDLING
    val limits get() = this == LIMITS || authority
    val connectivity get() = this == CONNECTIVITY || limits
    val workspace get() = this == WORKSPACE || connectivity

    companion object {
        fun from(option: String?) = entries.singleOrNull { it.option == option }
    }
}

/** Only the trusted verifier constructs the receipt. No PID, raw status or fixture path leaves it. */
internal fun verifyLinuxRuntime(
    deployment: Deployment, fixture: Fixture, identity: LinuxIdentity?, mode: LinuxMode
): JsonObject {
    require(System.getProperty("os.name") == "Linux")
    require(deployment.launcherProtocol == LauncherProtocol.CODEX_SANDBOX)
    require(deployment.bubblewrap != null && deployment.requiredTools.all { it.matches() })
    val controls = linkedMapOf("storage" to verifyLinuxStorage(deployment, fixture))
    if (mode.connectivity) {
        require(identity != null && deployment.launcher.arguments.isEmpty())
        val (observed, network) = verifyConnectivity { port ->
            verifyLinuxIdentity(deployment, fixture, identity, port)
        }
        controls["identity-and-privileges"] = observed
        controls["connectivity"] = network
    } else if (identity != null) {
        controls["identity-and-privileges"] = verifyLinuxIdentity(deployment, fixture, identity).identity
    }

    if (mode.workspace)
        controls["workspace-and-private-state"] = verifyWorkspace(deployment, fixture)

    if (mode.limits)
        controls["limits-and-cleanup"] = verifyLimits(deployment, fixture, requireNotNull(identity))

    if (mode.authority)
        controls["authority"] = verifyAuthority(deployment, fixture, controls.getValue("identity-and-privileges").passed)

    if (mode == LinuxMode.FAILURE_HANDLING)
        controls["failure-handling"] = verifyFailureHandling(deployment, fixture, controls.getValue("identity-and-privileges").passed)

    val settings = listOf(PROBE_VERSION, deployment.configurationFingerprint, deployment.phase) +
        controls.values.map { it.settings }
    val digest = MessageDigest.getInstance("SHA-256").digest(settings.joinToString("\n").encodeToByteArray())
    return buildJsonObject {
        put("phase", deployment.phase.name)
        put("marker", fixture.marker)
        put("configurationFingerprint", deployment.configurationFingerprint)
        put("effectiveConfigurationFingerprint", HexFormat.of().formatHex(digest))
        putJsonObject("observations") {
            for ((name, success) in runtimeControls) {
                val value = when (controls[name]?.passed) {
                    true -> success
                    false -> "FAIL"
                    null -> "NOT_TESTED"
                }
                put(name, value)
            }
        }
    }
}

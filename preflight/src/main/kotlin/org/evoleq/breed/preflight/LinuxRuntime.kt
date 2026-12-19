package org.evoleq.breed.preflight

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest
import java.util.HexFormat

internal data class LinuxControl(val passed: Boolean, val settings: String)

/** Only the trusted verifier constructs the receipt. No PID, raw status or fixture path leaves it. */
internal fun verifyLinuxRuntime(
    deployment: Deployment, fixture: Fixture, identity: LinuxIdentity?, workspace: Boolean
): JsonObject {
    require(System.getProperty("os.name") == "Linux")
    require(deployment.launcherProtocol == LauncherProtocol.CODEX_SANDBOX)
    require(deployment.bubblewrap != null && deployment.requiredTools.all { it.matches() })
    val controls = linkedMapOf("storage" to verifyLinuxStorage(deployment, fixture))
    if (identity != null)
        controls["identity-and-privileges"] = verifyLinuxIdentity(deployment, fixture, identity)

    if (workspace)
        controls["workspace-and-private-state"] = verifyWorkspace(deployment, fixture)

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

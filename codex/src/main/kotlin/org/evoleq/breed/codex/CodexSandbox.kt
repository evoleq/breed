package org.evoleq.breed.codex

import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Path

const val BREED_CODEX_PROFILE = "breed"

/** Use the same Codex permission profile for deterministic fixture commands and role turns. */
fun codexSandboxOptions(write: Boolean, protectedPaths: List<Path>): List<String> {
    if (protectedPaths.isEmpty()) return listOf("--sandbox", if (write) "workspace-write" else "read-only")
    val parent = if (write) ":workspace" else ":read-only"
    val denied = protectedPaths.distinct().joinToString(",", "{", "}") { path ->
        "${JsonPrimitive(path.toString())}=\"deny\""
    }
    return listOf("-c", "default_permissions=\"$BREED_CODEX_PROFILE\"",
        "-c", "permissions.$BREED_CODEX_PROFILE.extends=\"$parent\"",
        "-c", "permissions.$BREED_CODEX_PROFILE.filesystem=$denied")
}

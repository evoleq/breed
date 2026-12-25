package org.evoleq.breed.codex

import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

const val BREED_CODEX_PROFILE = "breed"

class MissingCodexScratch internal constructor() : IllegalArgumentException("Required Codex scratch is missing")

/** Breed launches only with explicit scratch. A rejected profile never reaches the launcher. */
fun <T> withCodexSandbox(
    write: Boolean, protectedPaths: List<Path>, scratch: Path, launch: (List<String>) -> T
): T = launch(codexSandboxOptions(write, protectedPaths, scratch))

/**
 * Both callers supply a fresh private directory and bind TMPDIR to that exact path.
 * Omitting scratch preserves the original two-argument API for external callers.
 */
@JvmOverloads
fun codexSandboxOptions(write: Boolean, protectedPaths: List<Path>, scratch: Path? = null): List<String> {
    if (protectedPaths.isEmpty() && scratch == null)
        return listOf("--sandbox", if (write) "workspace-write" else "read-only")
    val parent = if (write) ":workspace" else ":read-only"
    val rules = protectedPaths.distinct().map { path ->
        "${JsonPrimitive(path.toString())}=\"deny\""
    }.toMutableList()
    if (scratch != null) {
        if (Files.notExists(scratch, NOFOLLOW_LINKS)) throw MissingCodexScratch()
        require(scratch.parent != null && Files.isDirectory(scratch) && scratch == scratch.toRealPath())
        for (path in protectedPaths) {
            val protected = if (Files.exists(path)) path.toRealPath() else path.toAbsolutePath().normalize()
            require(!scratch.startsWith(protected) && !protected.startsWith(scratch)) {
                "Scratch and protected paths must be disjoint"
            }
        }
        // :workspace also grants the shared temporary directory by default.
        if (write) rules += "\":slash_tmp\"=\"read\""
        rules += "${JsonPrimitive(scratch.toString())}=\"write\""
    }
    val filesystem = rules.joinToString(",", "{", "}")
    return listOf("-c", "default_permissions=\"$BREED_CODEX_PROFILE\"",
        "-c", "permissions.$BREED_CODEX_PROFILE.extends=\"$parent\"",
        "-c", "permissions.$BREED_CODEX_PROFILE.filesystem=$filesystem")
}

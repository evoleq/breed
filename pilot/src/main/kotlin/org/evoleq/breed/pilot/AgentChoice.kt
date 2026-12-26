package org.evoleq.breed.pilot

import java.nio.file.Path

/** Each provider sees only its own authentication. API keys are not forwarded. */
internal enum class Provider(
    val executableKey: String, private val homeKey: String, private val homeDirectory: String,
    private val credentialFile: String, vararg extraKeys: String
) {
    CODEX("codexExecutable", "CODEX_HOME", ".codex", "auth.json"),
    CLAUDE("claudeExecutable", "CLAUDE_CONFIG_DIR", ".claude", ".credentials.json", "CLAUDE_CODE_OAUTH_TOKEN"),
    COPILOT("copilotExecutable", "COPILOT_HOME", ".copilot", "config.json", "COPILOT_GITHUB_TOKEN");

    val id = name.lowercase()
    val environmentKeys = setOf("HOME", "PATH", homeKey) + extraKeys

    /** The saved sign-in, which role commands must not read. */
    fun credentials(environment: Map<String, String>): Path? {
        val home = environment[homeKey]?.let(Path::of) ?: environment["HOME"]?.let { Path.of(it, homeDirectory) }
        return home?.normalize()?.resolve(credentialFile)
    }
}

internal data class AgentChoice(val provider: Provider, val model: String)

/** `provider` and `model` apply to both roles. A role that names its own provider also names its model. */
internal fun PilotConfiguration.agent(role: String): AgentChoice {
    checkRoleSettings(role)
    val ownProvider = optional("${role}Provider")
    val name = ownProvider ?: optional("provider") ?: Provider.CODEX.id
    val provider = requireNotNull(Provider.entries.singleOrNull { it.id == name }) {
        "Unknown pilot provider: $name. Expected codex, claude or copilot"
    }
    val model = requireNotNull(optional("${role}Model") ?: optional("model").takeIf { ownProvider == null }) {
        "Missing pilot setting: ${role}Model" + if (ownProvider == null) " or model" else ""
    }
    return AgentChoice(provider, model)
}

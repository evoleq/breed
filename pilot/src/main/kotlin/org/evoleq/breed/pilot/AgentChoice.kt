package org.evoleq.breed.pilot

import java.nio.file.Path

/** Each provider sees only its own authentication. API keys are not forwarded. */
internal enum class Provider(
    val executableKey: String, private val homeKey: String, private val homeDirectory: String,
    private val credentialFile: String, levels: String, vararg extraKeys: String
) {
    CODEX("codexExecutable", "CODEX_HOME", ".codex", "auth.json", "none minimal low medium high xhigh max ultra"),
    CLAUDE("claudeExecutable", "CLAUDE_CONFIG_DIR", ".claude", ".credentials.json", "low medium high xhigh max", "CLAUDE_CODE_OAUTH_TOKEN"),
    COPILOT("copilotExecutable", "COPILOT_HOME", ".copilot", "config.json",
        "none minimal low medium high xhigh max", "COPILOT_GITHUB_TOKEN");

    val id = name.lowercase()

    /** Reasoning effort from lowest to highest. A model may support fewer levels. */
    val efforts = levels.split(' ')
    val environmentKeys = setOf("HOME", "PATH", homeKey) + extraKeys

    /** The saved sign-in, which role commands must not read. */
    fun credentials(environment: Map<String, String>): Path? {
        val home = environment[homeKey]?.let(Path::of) ?: environment["HOME"]?.let { Path.of(it, homeDirectory) }
        return home?.normalize()?.resolve(credentialFile)
    }
}

internal data class AgentChoice(val provider: Provider, val model: String, val effort: String? = null) {
    override fun toString() = "${provider.id}:$model" + effort?.let { ":$it" }.orEmpty()
}

/**
 * `provider`, `model` and `effort` apply to both roles. A role that names its own provider also names
 * its model and does not inherit `effort`, because levels differ between providers.
 */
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
    val effort = optional("${role}Effort") ?: optional("effort").takeIf { ownProvider == null }
    require(effort == null || effort in provider.efforts) {
        "Unknown effort for ${provider.id}: $effort. Expected ${provider.efforts.joinToString()}"
    }
    return AgentChoice(provider, model, effort).also { limit(role)?.check(role, it) }
}

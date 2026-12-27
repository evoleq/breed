package org.evoleq.breed.pilot

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/** The owner's limits, checked through the same entry point an operator uses. No provider is started. */
fun main() {
    val directory = Files.createTempDirectory("breed-limits-")
    try {
        val mission = directory.resolve("mission.properties")
        val execution = directory.resolve("execution.properties")
        val base = """
            mission=limits
            project=sample
            runtimeDirectory=state
            verificationContract=sample-v1
            repository=source
            workspaceRoot=workspaces
        """.trimIndent()
        val limits = """
            claudeModels=haiku, sonnet, vendor/opus:1
            codexModels=small,large
            reviewerLimit=claude:vendor/opus:1:high, codex:small:medium
            implementorLimit=claude:sonnet:medium
        """.trimIndent()
        fun invoke(vararg command: String) = buildString {
            pilot(listOf(mission.toString(), *command), mapOf("BREED_PILOT_EXECUTION_CONFIG" to execution.toString()), { appendLine(it) })
        }
        fun configure(owner: String, choice: String) {
            Files.writeString(mission, "$base\n$owner")
            Files.writeString(execution, choice)
        }
        fun files() = if (!Files.exists(directory.resolve("state"))) emptyMap() else
            Files.list(directory.resolve("state")).use { all -> all.toList().associate { it to Files.readAllBytes(it).toList() } }
        fun permitted(choice: String, owner: String = limits) {
            configure(owner, choice)
            val shown = invoke("status")
            check("Settings for reviewer" in shown && "refused" !in shown) { shown }
        }
        fun refused(expected: String, choice: String, owner: String = limits) {
            configure(owner, choice)
            val before = files()
            val failure = runCatching { invoke("run") }.exceptionOrNull()
            check(failure is IllegalArgumentException && expected in failure.message.orEmpty()) { "Expected '$expected', got $failure" }
            check(files() == before) { "A refused choice changed the mission" }
        }
        fun both(model: String, effort: String) = "provider=claude\nmodel=$model\neffort=$effort"

        permitted(both("sonnet", "medium"))
        permitted(both("haiku", "low"))
        permitted(both("sonnet", "medium"))
        println("PASS a switch down and back up to the limit needs no approval")

        permitted(both("sonnet", "medium") + "\nreviewerModel=vendor/opus:1\nreviewerEffort=high")
        refused("exceeds the implementor limit claude:sonnet:medium", both("vendor/opus:1", "low"))
        refused("exceeds the implementor limit claude:sonnet:medium", both("haiku", "high"))
        refused("exceeds the reviewer limit", both("sonnet", "medium") + "\nreviewerEffort=max")
        println("PASS model and effort must both stay within the limit of their own role")

        refused("not listed in claudeModels", both("other", "low"))
        refused("not listed in claudeModels", both("Sonnet", "low"))
        refused("Provider copilot is not permitted for reviewer", "provider=copilot\nmodel=sonnet\neffort=low")
        refused("reviewerEffort is required", "provider=claude\nmodel=haiku")
        refused("implementorEffort is required", both("haiku", "low") + "\nimplementorProvider=claude\nimplementorModel=haiku")
        permitted(both("haiku", "low") + "\nreviewerProvider=codex\nreviewerModel=small\nreviewerEffort=minimal")
        refused("exceeds the reviewer limit codex:small:medium",
            both("haiku", "low") + "\nreviewerProvider=codex\nreviewerModel=large\nreviewerEffort=low")
        println("PASS unlisted models, other providers and a missing effort are refused")

        listOf("implementorLimit=claude:vendor/opus:1:max", "claudeModels=vendor/opus:1,sonnet,haiku").forEach {
            refused("Unsupported execution settings", both("vendor/opus:1", "max") + "\n$it")
        }
        println("PASS the execution file cannot raise a limit")

        val low = both("haiku", "low")
        refused("Missing pilot setting: claudeModels", low, "reviewerLimit=claude:haiku:low")
        refused("Empty or repeated model", low, "claudeModels=haiku,haiku\nreviewerLimit=claude:haiku:low")
        refused("Empty or repeated model", low, "claudeModels=haiku,\nreviewerLimit=claude:haiku:low")
        refused("is not listed", low, "claudeModels=haiku\nreviewerLimit=claude:opus:low")
        refused("is not listed", low, "claudeModels=haiku\nreviewerLimit=claude:low")
        refused("Expected provider:model:effort", low, "claudeModels=haiku\nreviewerLimit=claude:haiku")
        refused("Expected provider:model:effort", low, "claudeModels=haiku\nreviewerLimit=other:haiku:low")
        refused("Repeated provider", low, "claudeModels=haiku\nreviewerLimit=claude:haiku:low,claude:haiku:max")
        refused("Empty role setting: reviewerLimit", low, "reviewerLimit=")
        for (key in listOf("reviewerLimits", "implmentorLimit", "limit", "claudeModel")) {
            refused("Unsupported pilot settings: $key", low, "$key=claude:haiku:low")
        }
        println("PASS an incomplete or misspelled limit is an error and never means unlimited")

        refused("Unknown effort for claude: minimal", both("haiku", "minimal"), "")
        permitted("provider=claude\nmodel=anything", "")
        println("PASS configurations without limits keep working")

        configure(limits, both("vendor/opus:1", "max"))
        check("Settings for implementor: refused" in invoke("status") && "exceeds the implementor limit" in invoke("status"))
        check(invoke("wake-at").isEmpty())
        check("HALTED" in invoke("stop", "stop-1", "Wrong settings"))
        println("PASS status and stop work while the agent settings are refused")

        recordsChangesOnce(directory.resolve("log"))
        println("PASS changed choices are recorded with their reason")
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private fun recordsChangesOnce(directory: Path) {
    val now = Instant.parse("2026-01-01T00:00:00Z")
    val strong = AgentChoice(Provider.CLAUDE, "opus", "high")
    val cheap = AgentChoice(Provider.CLAUDE, "haiku", "low")
    fun record(role: String, choice: AgentChoice, reason: String?, second: Long) =
        recordChoice(directory, role, second, choice, reason, now.plusSeconds(second))
    record("reviewer", strong, null, 0)
    record("implementor", cheap, null, 0)
    record("reviewer", strong, "unused", 1)
    record("reviewer", cheap, "small\tchange\nforged line", 2)
    check(Files.readAllLines(directory.resolve("role-settings.log")) == listOf(
        "2026-01-01T00:00:00Z\treviewer\t0\t-\tclaude:opus:high\t-",
        "2026-01-01T00:00:00Z\timplementor\t0\t-\tclaude:haiku:low\t-",
        "2026-01-01T00:00:02Z\treviewer\t2\tclaude:opus:high\tclaude:haiku:low\tsmall change forged line"
    ))
}

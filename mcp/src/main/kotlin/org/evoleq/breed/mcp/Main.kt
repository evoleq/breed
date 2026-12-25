package org.evoleq.breed.mcp

import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcpStatelessStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolAnnotations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.evoleq.breed.pilot.PilotConfiguration
import org.evoleq.breed.runner.FileMissionStore
import org.evoleq.breed.runner.MissionStore
import org.evoleq.breed.runner.Update
import org.evoleq.breed.runner.nextNotice
import java.nio.file.Path

fun main(args: Array<String>) {
    require(args.size == 1) { "Usage: mcp CONFIG" }
    val config = PilotConfiguration.load(Path.of(args.single()))
    val stateRoot = Path.of("/var/lib/breed/state")
    val directory = config.runtimeDirectory
    require(directory != stateRoot && directory.startsWith(stateRoot)) {
        "runtimeDirectory must be inside /var/lib/breed/state"
    }
    val store = FileMissionStore(directory, config.initialCooperation())
    store.transact { Update(it, Unit) }

    val host = System.getenv("BREED_MCP_BIND") ?: "127.0.0.1"
    embeddedServer(CIO, host = host, port = 8740) {
        breedMcp(config.project, store)
    }.start(wait = true)
}

internal fun Application.breedMcp(project: String, store: MissionStore) {
    mcpStatelessStreamableHttp(allowedOrigins = emptyList()) {
        Server(
            serverInfo = Implementation(name = "breed", version = "0.1.0-alpha.1"),
            options = ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools()))
        ).apply {
            addTool(
                name = "breed_status",
                description = "Read the current Breed mission, revision, phase and next action.",
                toolAnnotations = ToolAnnotations(readOnlyHint = true, openWorldHint = false)
            ) { call ->
                if (!call.params.arguments.isNullOrEmpty()) {
                    CallToolResult(content = listOf(TextContent("breed_status takes no arguments.")), isError = true)
                } else {
                    val status = withContext(Dispatchers.IO) {
                        val snapshot = store.transact { Update(it, it) }
                        val next = snapshot.nextNotice()
                        buildJsonObject {
                            put("project", project)
                            put("mission", snapshot.state.mission)
                            put("revision", snapshot.state.revision)
                            put("phase", snapshot.state.phase.name)
                            putJsonObject("nextAction") {
                                put("kind", next.kind.name)
                                next.to?.let { put("to", it.name) }
                                next.targetId?.let { put("targetId", it) }
                                next.eventId?.let { put("eventId", it) }
                                put("responseRequired", next.requiresResponse)
                                put("summary", next.text.lineSequence().first().take(512))
                            }
                        }
                    }
                    CallToolResult(content = listOf(TextContent(status.toString())), structuredContent = status)
                }
            }
        }
    }
}

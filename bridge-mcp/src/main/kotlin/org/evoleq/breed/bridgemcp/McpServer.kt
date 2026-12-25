package org.evoleq.breed.bridgemcp

import io.ktor.server.application.Application
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolAnnotations
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private val pingSchema = ToolSchema(
    properties = buildJsonObject {
        put("nonce", buildJsonObject {
            put("type", "string")
            put("description", "Caller-supplied correlation value; 1..128 ASCII characters from A-Z, a-z, 0-9, _ or -.")
        })
    },
    required = listOf("nonce"),
)

private val emptySchema = ToolSchema(properties = buildJsonObject {}, required = emptyList())

fun Application.configureMcpServer(gateway: GatewayClient) {
    mcpStreamableHttp(path = "/mcp") { createServer(gateway) }
}

private fun createServer(gateway: GatewayClient): Server = Server(
    Implementation(name = "evoleq-bridge", version = "0.1.0"),
    ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = false))),
).also { server ->
    server.addTool(
        name = "bridge_ping",
        description = "Ask the configured Evoleq Bridge client for a fresh UTC liveness observation.",
        inputSchema = pingSchema,
        toolAnnotations = ToolAnnotations(readOnlyHint = true, openWorldHint = false),
    ) { request ->
        val rawNonce = request.arguments?.get("nonce")?.jsonPrimitive?.content
            ?: return@addTool CallToolResult(isError = true, content = listOf(TextContent("nonce is required")))
        when (val input = BridgePingInput.parse(rawNonce)) {
            is BridgePingInput.Invalid -> CallToolResult(isError = true, content = listOf(TextContent(input.reason)))
            is BridgePingInput.Valid -> gateway.call(input.nonce)
        }
    }

    server.addTool(
        name = "workstation_status",
        description = "Read the authenticated workstation's local runtime identity and JVM status.",
        inputSchema = emptySchema,
        toolAnnotations = ToolAnnotations(readOnlyHint = true, openWorldHint = false),
    ) { gateway.status() }
}
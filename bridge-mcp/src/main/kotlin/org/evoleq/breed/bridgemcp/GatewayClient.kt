package org.evoleq.breed.bridgemcp

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent

class GatewayClient(
    private val client: HttpClient,
    private val url: String,
    private val token: String,
) {
    private val statusUrl = url.substringBeforeLast("/") + "/status"

    suspend fun call(nonce: BridgeNonce): CallToolResult {
        return try {
            val response = client.post(url) {
                header("Content-Type", "text/plain")
                header("Authorization", "Bearer $token")
                setBody(nonce.value.toByteArray(Charsets.US_ASCII))
            }
            result(response.status, response.bodyAsText())
        } catch (_: Exception) {
            CallToolResult(isError = true, content = listOf(TextContent("bridge request could not be completed")))
        }
    }

    suspend fun status(): CallToolResult {
        return try {
            val response = client.get(statusUrl) { header("Authorization", "Bearer $token") }
            result(response.status, response.bodyAsText())
        } catch (_: Exception) {
            CallToolResult(isError = true, content = listOf(TextContent("bridge status request could not be completed")))
        }
    }

    private fun result(status: HttpStatusCode, body: String): CallToolResult = when (status) {
        HttpStatusCode.OK -> CallToolResult(content = listOf(TextContent(body)))
        HttpStatusCode.Unauthorized -> CallToolResult(isError = true, content = listOf(TextContent("bridge authorization rejected")))
        HttpStatusCode.UnsupportedMediaType -> CallToolResult(isError = true, content = listOf(TextContent("bridge rejected the request content type")))
        HttpStatusCode.ServiceUnavailable -> CallToolResult(isError = true, content = listOf(TextContent("bridge client is offline")))
        HttpStatusCode.Conflict -> CallToolResult(isError = true, content = listOf(TextContent("bridge is busy")))
        HttpStatusCode.GatewayTimeout -> CallToolResult(isError = true, content = listOf(TextContent("bridge timed out")))
        else -> CallToolResult(isError = true, content = listOf(TextContent("bridge request failed with HTTP " + status.value)))
    }
}
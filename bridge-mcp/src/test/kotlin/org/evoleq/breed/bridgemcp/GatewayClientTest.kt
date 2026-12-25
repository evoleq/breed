package org.evoleq.breed.bridgemcp

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.ktor.http.content.OutgoingContent

class GatewayClientTest {
    @Test
    fun sendsExactGatewayContract() {
        lateinit var requestData: HttpRequestData
        val engine = MockEngine(MockEngineConfig).apply {
            addHandler { request ->
                requestData = request
                respond(
                    content = """{"status":"ok","via":"bridge","nonce":"mcp-test-1","observedAt":"2026-12-24T13:00:00Z"}""",
                    status = HttpStatusCode.OK,
                    headers = io.ktor.http.headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }

        HttpClient(engine).use { client ->
            val result = kotlinx.coroutines.runBlocking {
                GatewayClient(client, "http://gateway/v1/ping", "a".repeat(64))
                    .call(BridgeNonce.parse("mcp-test-1")!!)
            }

            assertFalse(result.isError == true)
            assertEquals("text/plain", requestData.headers[HttpHeaders.ContentType])
            assertEquals("Bearer " + "a".repeat(64), requestData.headers[HttpHeaders.Authorization])
            val body = requestData.body
            require(body is OutgoingContent.ByteArrayContent)
            assertEquals("mcp-test-1", body.bytes().toString(Charsets.US_ASCII))
        }
    }
}

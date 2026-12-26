package org.evoleq.breed.bridgemcp

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

fun main() {
    val port = System.getenv("MCP_PORT")?.toIntOrNull() ?: 3000
    require(port in 1..65535)
    val bindHost = System.getenv("MCP_BIND_HOST") ?: "0.0.0.0"
    val gatewayUrl = requireEnv("BRIDGE_GATEWAY_URL")
    val gatewayTokenFile = requireEnv("BRIDGE_GATEWAY_TOKEN_FILE")

    HttpClient(CIO).use { client ->
        val gateway = GatewayClient(
            client = client,
            url = gatewayUrl,
            token = SecretFile.read(gatewayTokenFile),
        )
        embeddedServer(Netty, host = bindHost, port = port) {
            configureMcpServer(gateway)
        }.start(wait = true)
    }
}

private fun requireEnv(name: String): String =
    requireNotNull(System.getenv(name)) { "$name must be configured" }

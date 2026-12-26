package org.evoleq.breed.bridge

import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import kotlin.concurrent.thread

/** Real endpoints on loopback, with the same file loader and outbound client as the image. */
internal class ServiceTest {
    private val net = Loopback()
    private val identities = net.serviceIdentities()
    private val secret = "1".repeat(64)

    fun oneCallerCannotSupplyAnInvalidOrAmbiguousToken() {
        invalid { PingToken("") }
        invalid { PingToken("z".repeat(64)) }
        val token = PingToken(secret)
        check(!token.accepts(listOf("Bearer $secret", "Bearer $secret")))
        check(!token.accepts(null))
        check(token.accepts(listOf("Bearer $secret")))
    }

    fun authorizedPingUsesExactlyOneAuthenticatedConnection() = withGateway { gateway ->
        val http = Requests(gateway.httpPort)
        http.expect(503)
        val client = connect(gateway)
        http.expect(401, token = "2".repeat(64))
        http.expect(404, path = "/v1/ping?target=other")
        http.expect(400, nonce = "bad nonce")
        http.expect(400, nonce = "a".repeat(129))
        check(gateway.ready())
        val result = http.expect(200)
        val reply = accepted(client.get(8, TimeUnit.SECONDS))
        check(reply.client == net.target && reply.nonce != Nonce("probe"))
        check(result == """{"status":"ok","via":"bridge","nonce":"probe","observedAt":"${reply.observedAt}"}""")
        http.expect(503)
    }

    fun rejectedPeerCannotReplaceWaitingClient() = withGateway { gateway ->
        val client = connect(gateway)
        val alien = LocalEndpoint(ClientConfig(net.target), net.route.caller, net.route.gateway, net.clock.instant())
        val socket = net.callerTls.socketFactory.createSocket("localhost", gateway.clientPort) as javax.net.ssl.SSLSocket
        check(answerOnce(alien, socket, net.clock) is PingResult.Rejected)
        Requests(gateway.httpPort).expect(200)
        accepted(client.get(8, TimeUnit.SECONDS))
    }

    fun stopBreaksTheIdleReadAndPreventsReconnect() = withGateway { gateway ->
        val client = OutboundClient(identities.second, net.target, SNIHostName("localhost"), gateway.clientPort, net.clock)
        val loop = FutureTask { client.run() }
        client.use {
            thread(isDaemon = true) { loop.run() }
            awaitClient(gateway, loop)
        }
        loop.get(3, TimeUnit.SECONDS)
        rejected(client.connectOnce(), PingFailure.REVOKED)
    }

    private fun connect(gateway: GatewayHost): FutureTask<PingResult<PingReply>> {
        val task = FutureTask {
            OutboundClient(identities.second, net.target, SNIHostName("localhost"), gateway.clientPort, net.clock)
                .use { it.connectOnce() }
        }
        thread(isDaemon = true) { task.run() }
        awaitClient(gateway, task)
        return task
    }

    private fun awaitClient(gateway: GatewayHost, task: FutureTask<*>) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (!gateway.ready() && !task.isDone && System.nanoTime() < end) Thread.sleep(10)
        check(gateway.ready()) { "No authenticated responder" }
    }

    private fun withGateway(scenario: (GatewayHost) -> Unit) {
        val local = InetSocketAddress("localhost", 0)
        val host = GatewayHost(identities.first, net.target, PingToken(secret), net.clock, local, local)
        val serving = FutureTask { host.serve() }
        thread(isDaemon = true) { serving.run() }
        host.use(scenario)
        serving.get(8, TimeUnit.SECONDS)
    }

    private inner class Requests(private val port: Int) {
        fun expect(status: Int, nonce: String = "probe", path: String = "/v1/ping", token: String = secret): String {
            val url = URI("http://localhost:$port$path").toURL()
            val connection = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                connection.connectTimeout = 2_000
                connection.readTimeout = 8_000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "text/plain")
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setFixedLengthStreamingMode(nonce.length)
                connection.outputStream.use { it.write(nonce.toByteArray()) }
                check(connection.responseCode == status) { "Expected $status, received ${connection.responseCode}" }
                check(connection.getHeaderField("Cache-Control") == "no-store")
                return if (status == 200) connection.inputStream.bufferedReader().use { it.readText() } else ""
            } finally {
                connection.disconnect()
            }
        }
    }
}

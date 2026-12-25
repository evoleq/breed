package org.evoleq.breed.bridge

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket

/** The single service entry point has no default mode or default destination. */
internal object BridgeService {
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val directory = Path.of("/run/bridge")
            val target = ClientId(requireNotNull(System.getenv("BRIDGE_TARGET")))
            val identity = BridgeIdentity.load(directory)
            val clock = Clock.systemUTC()
            when (args.single()) {
                "gateway" -> {
                    val token = PingToken(Files.readString(directory.resolve("token")).trimEnd('\r', '\n'))
                    val host = GatewayHost(identity, target, token, clock, InetSocketAddress(8080), InetSocketAddress(9443))
                    Runtime.getRuntime().addShutdownHook(Thread { host.close() })
                    host.use { it.serve() }
                }
                "client" -> {
                    val host = SNIHostName(requireNotNull(System.getenv("BRIDGE_HOST")))
                    val port = (System.getenv("BRIDGE_PORT") ?: "443").toInt()
                    require(port in 1..65535)
                    val client = OutboundClient(identity, target, host, port, clock)
                    Runtime.getRuntime().addShutdownHook(Thread { client.close() })
                    client.use { it.run() }
                }
                else -> error("Expected gateway or client")
            }
        } catch (_: Exception) {
            System.err.println("Bridge stopped. Check mode, mounts, identity, clock and listen addresses.")
            kotlin.system.exitProcess(1)
        }
    }
}

private fun deadlines() = ScheduledThreadPoolExecutor(1).apply {
    removeOnCancelPolicy = true
}

/** The host owns the listener, bounded HTTP execution, waiting connection and cancellation. */
internal class GatewayHost(
    identity: BridgeIdentity,
    target: ClientId,
    token: PingToken,
    clock: Clock,
    httpAddress: InetSocketAddress,
    clientAddress: InetSocketAddress
) : AutoCloseable {
    private val route = ResponderRoute(target, identity.local, identity.peer, clock.instant())
    private val relay = PingRelay(route, clock)
    private val statusRelay = StatusRelay(route, clock)
    private val timers = deadlines()
    private val inbox = ResponderInbox(route, clock, timers)
    private val workers = Executors.newFixedThreadPool(4)
    private val stopped = AtomicBoolean()
    private val http = HttpServer.create()
    private val listener = identity.tls.serverSocketFactory.createServerSocket()

    init {
        try {
            http.bind(httpAddress, 8)
            listener.bind(clientAddress, 8)
            http.executor = workers
            http.createContext("/", PingHttp(token, target, relay, statusRelay, inbox::take))
            http.start()
        } catch (failure: Exception) {
            close()
            throw failure
        }
    }

    val httpPort get() = http.address.port
    val clientPort get() = listener.localPort
    fun ready() = inbox.ready()
    fun serve() = inbox.listen(listener)

    override fun close() {
        if (!stopped.compareAndSet(false, true)) return
        relay.revoke()
        listener.close()
        inbox.close()
        http.stop(0)
        workers.shutdownNow()
        // Retain already armed deadlines on a handshake or a claimed socket.
        timers.shutdown()
    }
}

/** A retry establishes a new idle connection. A consumed challenge is never resent. */
internal class OutboundClient(
    private val identity: BridgeIdentity,
    target: ClientId,
    private val host: SNIHostName,
    private val port: Int,
    private val clock: Clock
) : AutoCloseable {
    private val endpoint = LocalEndpoint(ClientConfig(target), identity.local, identity.peer, clock.instant())
    private val timers = deadlines()
    private val stopped = CountDownLatch(1)
    private var active: Socket? = null

    fun run() {
        var backoff = 1L
        while (stopped.count != 0L && !Thread.currentThread().isInterrupted) {
            val started = System.nanoTime()
            val result = connectOnce()
            if (result is PingResult.Accepted) {
                backoff = 1
                continue
            }
            if (System.nanoTime() - started >= TimeUnit.SECONDS.toNanos(30)) backoff = 1
            if (stopped.await(backoff, TimeUnit.SECONDS)) return
            backoff = (backoff * 2).coerceAtMost(15)
        }
    }

    fun connectOnce(): PingResult<PingReply> = transport {
        Socket().use { raw ->
            val alarm = synchronized(this) {
                if (stopped.count == 0L) return@transport PingResult.Rejected(PingFailure.REVOKED)
                if (active != null) return@transport PingResult.Rejected(PingFailure.BUSY)
                active = raw
                timers.schedule({ raw.close() }, 65, TimeUnit.SECONDS)
            }
            try {
                raw.connect(InetSocketAddress(host.asciiName, port), 5_000)
                val tls = identity.tls.socketFactory.createSocket(raw, host.asciiName, port, true) as SSLSocket
                tls.sslParameters = tls.sslParameters.apply { serverNames = listOf(host) }
                answerConnection(endpoint, tls, clock, waitMillis = 55_000)
            } finally {
                alarm.cancel(false)
                synchronized(this) { active = null }
            }
        }
    }

    override fun close() {
        val socket = synchronized(this) {
            stopped.countDown()
            active
        }
        timers.shutdownNow()
        socket?.close()
    }
}

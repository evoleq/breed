package org.evoleq.breed.bridge

import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Test process only. Exports exclusively the fixture's throwaway caller key. */
internal object DesktopInterop {
    @JvmStatic
    fun main(args: Array<String>) {
        val net = Loopback()
        val dir = Files.createTempDirectory("desktop-ping-")
        fun pem(name: String, kind: String, bytes: ByteArray): String {
            val value = Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(bytes)
            return Files.writeString(dir.resolve(name), "-----BEGIN $kind-----\n$value\n-----END $kind-----\n").toString()
        }

        var child: Process? = null
        try {
            val response = net.desktopCall { port, key ->
                val gateway = pem("gateway.pem", "CERTIFICATE", net.route.gateway.encoded)
                val launcher = ProcessBuilder("node", "desktop/interop.mjs").inheritIO()
                launcher.environment().apply {
                    clear()
                    put("BREED_PING_HOST", "127.0.0.1")
                    put("BREED_PING_PORT", port.toString())
                    put("BREED_PING_TARGET", net.target.value)
                    put("BREED_PING_CA", gateway)
                    put("BREED_PING_GATEWAY_CERT", gateway)
                    put("BREED_PING_CALLER_CERT", pem("caller.pem", "CERTIFICATE", net.route.caller.encoded))
                    put("BREED_PING_CALLER_KEY", pem("caller.key", "PRIVATE KEY", key))
                }
                child = launcher.start()
            }
            check(accepted(response).client == net.target)
            val process = checkNotNull(child)
            check(process.waitFor(12, TimeUnit.SECONDS) && process.exitValue() == 0)
            println("PASS desktop MCP through Kotlin gateway and responder")
        } finally {
            child?.let { if (it.isAlive) it.destroyForcibly().waitFor() }
            listOf("caller.key", "caller.pem", "gateway.pem").forEach { Files.deleteIfExists(dir.resolve(it)) }
            Files.deleteIfExists(dir)
        }
    }
}

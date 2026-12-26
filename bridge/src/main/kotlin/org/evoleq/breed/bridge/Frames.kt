package org.evoleq.breed.bridge

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.ProtocolException
import java.time.Instant
import java.time.format.DateTimeParseException

internal data class PingCall(val target: ClientId, val nonce: Nonce)

internal fun InputStream.readCall(): PingCall =
    frame("PING/1", 2) { PingCall(ClientId(it[0]), Nonce(it[1])) }

internal fun OutputStream.writeChallenge(request: PingRequest) = with(request) {
    send("CHALLENGE/1 ${client.value} ${nonce.value} $issuedAt $deadline")
}

internal fun InputStream.readChallenge(): PingRequest =
    frame("CHALLENGE/1", 4) {
        PingRequest(ClientId(it[0]), Nonce(it[1]), Instant.parse(it[2]), Instant.parse(it[3]))
    }

internal fun OutputStream.writeReply(reply: PingReply) = with(reply) {
    send("PONG/1 ${client.value} ${nonce.value} $observedAt")
}

internal fun InputStream.readReply(): PingReply =
    frame("PONG/1", 3) { PingReply(ClientId(it[0]), Nonce(it[1]), Instant.parse(it[2])) }

private fun OutputStream.send(line: String) {
    write("$line\n".toByteArray(Charsets.US_ASCII))
    flush()
}

// One frame per direction. Never allocate a line of peer-controlled length.
private fun <T> InputStream.frame(verb: String, fields: Int, decode: (List<String>) -> T): T {
    val line = StringBuilder()
    while (true) {
        val byte = read()
        if (byte == -1) throw EOFException()
        if (byte == 10) break
        if (byte !in 32..126 || line.length == 320) throw ProtocolException()
        line.append(byte.toChar())
    }
    val parts = line.split(' ')
    if (parts.size != fields + 1 || parts.first() != verb || parts.any { it.isEmpty() })
        throw ProtocolException()
    return try {
        decode(parts.drop(1))
    } catch (_: IllegalArgumentException) {
        throw ProtocolException()
    } catch (_: DateTimeParseException) {
        throw ProtocolException()
    }
}

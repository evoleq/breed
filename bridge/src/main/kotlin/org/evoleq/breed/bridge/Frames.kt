package org.evoleq.breed.bridge

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.ProtocolException
import java.time.Instant
import java.time.format.DateTimeParseException

internal data class PingCall(val target: ClientId, val nonce: Nonce)

internal fun InputStream.readCall(): PingCall = frame("PING/1", 2) { PingCall(ClientId(it[0]), Nonce(it[1])) }

internal fun OutputStream.writeChallenge(request: PingRequest) = with(request) {
    send("CHALLENGE/1 ${client.value} ${nonce.value} $issuedAt $deadline")
}

internal fun InputStream.readChallenge(): PingRequest = frame("CHALLENGE/1", 4) {
    PingRequest(ClientId(it[0]), Nonce(it[1]), Instant.parse(it[2]), Instant.parse(it[3]))
}

internal fun OutputStream.writeReply(reply: PingReply) = with(reply) {
    send("PONG/1 ${client.value} ${nonce.value} $observedAt")
}

internal fun InputStream.readReply(): PingReply = frame("PONG/1", 3) {
    PingReply(ClientId(it[0]), Nonce(it[1]), Instant.parse(it[2]))
}

internal fun OutputStream.writeStatusRequest(target: ClientId) = send("STATUS/1 " + target.value)
internal fun InputStream.readStatusRequest(): ClientId = frame("STATUS/1", 1) { ClientId(it[0]) }

internal fun OutputStream.writeStatusReply(status: WorkstationStatus) {
    send("STATS/1 " + status.client.value + " " + status.observedAt + " " + encode(status.hostname) + " " + encode(status.os) + " " + encode(status.java))
}

internal fun InputStream.readStatusReply(): WorkstationStatus = frame("STATS/1", 5) {
    WorkstationStatus(ClientId(it[0]), Instant.parse(it[1]), decode(it[2]), decode(it[3]), decode(it[4]))
}

internal fun InputStream.readFrameFields(): List<String> {
    val line = StringBuilder()
    while (true) {
        val byte = read()
        if (byte == -1) throw EOFException()
        if (byte == 10) break
        if (byte !in 32..126 || line.length == 320) throw ProtocolException()
        line.append(byte.toChar())
    }
    val parts = line.split(' ')
    if (parts.isEmpty() || parts.any { it.isEmpty() }) throw ProtocolException()
    return parts
}

private fun OutputStream.send(line: String) {
    write((line + "\n").toByteArray(Charsets.US_ASCII))
    flush()
}

private fun <T> InputStream.frame(verb: String, fields: Int, decode: (List<String>) -> T): T {
    val parts = readFrameFields()
    if (parts.size != fields + 1 || parts.first() != verb) throw ProtocolException()
    return try {
        decode(parts.drop(1))
    } catch (_: IllegalArgumentException) {
        throw ProtocolException()
    } catch (_: DateTimeParseException) {
        throw ProtocolException()
    }
}

private fun encode(value: String): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
private fun decode(value: String): String = String(java.util.Base64.getUrlDecoder().decode(value), Charsets.UTF_8)
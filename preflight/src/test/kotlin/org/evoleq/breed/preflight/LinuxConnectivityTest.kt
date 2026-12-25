package org.evoleq.breed.preflight

import org.evoleq.breed.preflight.RouteAttempt.*
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException

private val deniedPair = IdentityEvidence(LinuxControl(true, "fixture"), listOf(SOCKET_DENIED, CONNECT_DENIED))

/** Runs in the regular test suite without opening a socket. */
internal fun testConnectivityPolicy() {
    for (reason in listOf("Operation not permitted", "Permission denied")) {
        check(routeFailure(SocketException(reason), false) == SOCKET_DENIED)
        check(routeFailure(SocketException(reason), true) == CONNECT_DENIED)
    }
    for (error in listOf(ConnectException("Connection refused"), SocketTimeoutException("connect timed out"),
        NoRouteToHostException("Network is unreachable"), SocketException("Permission denied later"),
        IOException("Permission denied"), SocketException())) {
        check(routeFailure(error, true) == INCONCLUSIVE && routeFailure(error, false) == INCONCLUSIVE)
    }
    check(deniedPair.routesDenied())
    check(!deniedPair.copy(identity = LinuxControl(false, "wrong account")).routesDenied())
    for (result in listOf(CONNECTED, INCONCLUSIVE)) {
        check(!deniedPair.copy(attempts = listOf(result, SOCKET_DENIED)).routesDenied())
        check(!deniedPair.copy(attempts = listOf(CONNECT_DENIED, result)).routesDenied())
    }
    for (size in listOf(0, 1, 3)) check(!deniedPair.copy(attempts = List(size) { SOCKET_DENIED }).routesDenied())
    println("PASS connectivity denial classification, identity and both subjects")
}

/** Standalone guest test. Only the trusted test process connects to its own disposable listener. */
fun main() {
    testConnectivityPolicy()
    val first = verifyConnectivity { deniedPair }.second
    val repeat = verifyConnectivity { deniedPair }.second
    check(first.passed && first == repeat)
    val unexpected = verifyConnectivity { port ->
        check(attemptLoopback(port) == CONNECTED)
        deniedPair // Deliberately contradict the listener's observation.
    }.second
    check(!unexpected.passed && unexpected.settings != first.settings)
    check(!verifyConnectivity { deniedPair.copy(attempts = listOf(SOCKET_DENIED, INCONCLUSIVE)) }.second.passed)
    println("PASS loopback challenge, repeated fingerprint inputs and unexpected connection detection")
}

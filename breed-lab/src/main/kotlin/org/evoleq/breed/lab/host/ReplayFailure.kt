package org.evoleq.breed.lab.host

import java.lang.reflect.InvocationTargetException

/** UI projection only: retain the original failure and never publish its raw message. */
internal fun replayFailureText(failure: Throwable): String {
    val detail = unwrapReplayFailure(failure)
    val kind = detail.javaClass.simpleName.take(96)
        .filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_' }
        .ifBlank { "failure" }
    return "Replay unavailable: $kind"
}

/** Host effect boundary: diagnostics retain the original wrappers, stack and causes. */
internal fun reportReplayFailure(failure: Throwable, log: (Throwable) -> Unit): String {
    log(failure)
    return replayFailureText(failure)
}

// Match the existing eight-wrapper limit, including malformed or cyclic chains.
private tailrec fun unwrapReplayFailure(failure: Throwable, remaining: Int = 8): Throwable {
    if (remaining == 0) return failure
    val target = (failure as? InvocationTargetException)?.targetException ?: return failure
    return unwrapReplayFailure(target, remaining - 1)
}

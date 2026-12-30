package org.evoleq.breed.archive.cli

import org.evoleq.breed.archive.*
import java.nio.file.Path
import java.util.UUID

/** No console output, external processes, or directory discovery during parsing. Reports stay local. */
fun continuousCommand(args: Array<String>): Int {
    if (args.size < 5 || args[0] != "--continuous-config" || args[3] != "--registration") return 20
    val operation = args[2]
    if (when (operation) {
        "queue-status" -> args.size != 7 || args[5] != "--report"
        "queue-plan", "queue-archive" -> args.size != 9 || args[5] != "--capture" || args[7] != if (operation == "queue-plan") "--report" else "--approval"
        "queue-deliver" -> args.size != 7 || args[5] != "--capture"
        else -> true
    }) return 20
    val registration: UUID
    val capture: UUID?
    val config: ContinuousConfiguration
    try {
        fun uuid(value: String) = UUID.fromString(value).also { require(it.toString() == value) }
        registration = uuid(args[4]); capture = if (operation == "queue-status") null else uuid(args[6])
        if (operation == "queue-archive") require(args[8].matches(Regex("[0-9a-f]{64}")))
        config = ContinuousConfiguration.load(Path.of(args[1]))
    } catch (_: Exception) { return 20 }
    return try {
        val store = ContinuousStore(config)
        val reg = store.registration(registration)
        val worker = ContinuousWorker(store)
        when (operation) {
            "queue-status" -> writeContinuousReport(Path.of(args[6]), config, "queue-status.txt",
                worker.status(reg).joinToString("\n", postfix = "\n") { "${it.sequence} ${it.capture} ${it.state} ${it.archival} revision=${it.revision ?: "unknown"} phase=${it.phase ?: "unknown"} preparedAt=${it.preparedAt} attempts=${it.attempts}/${it.attemptLimit} package=${it.packageId ?: "none"}" }.toByteArray())
            "queue-plan" -> writeContinuousReport(Path.of(args[8]), config, "selection.sha256", (worker.plan(reg, requireNotNull(capture)).digest() + "\n").toByteArray())
            "queue-archive" -> worker.archive(reg, requireNotNull(capture), args[8])
            "queue-deliver" -> {
                val state = worker.deliver(reg, requireNotNull(capture)).state
                return if (state in setOf(DeliveryState.DELIVERED, DeliveryState.ALREADY_DELIVERED)) 0 else 76
            }
        }
        0
    } catch (error: ContinuousFailure) {
        when (error.code) { ContinuousCode.CONFIGURATION -> 20; ContinuousCode.BUSY -> 70; ContinuousCode.CAPACITY -> 71
            ContinuousCode.CONFLICT, ContinuousCode.RECOVERY_REQUIRED -> 72; ContinuousCode.POLICY_BLOCKED -> 73; ContinuousCode.IO -> 74 }
    } catch (_: RescueFailure) { 75 } catch (_: Exception) { 74 }
}

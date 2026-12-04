package org.evoleq.breed.runner

import org.evoleq.breed.core.Role
import java.math.BigDecimal

enum class UsageCoverage { UNKNOWN, PARTIAL, COMPLETE }
enum class DispatchOutcome { STARTED, APPLIED, REJECTED, REVOKED, UNCERTAIN, HISTORICAL, QUOTA_DEFERRED, RECONCILED_RETRY }

/** Provider-returned or independently measured request metadata, not model prose.
 * Null means unavailable, including for totalTokens. Cached/reasoning counts may
 * be subsets of input/output; never add them to the reported total. */
data class RequestUsage(
    val requestId: String,
    val provider: String,
    val model: String? = null,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val totalTokens: Long? = null,
    val credits: BigDecimal? = null,
    val creditUnit: String? = null,
    val evidenceRef: String
) {
    init {
        require(listOfNotNull(requestId, provider, model, creditUnit, evidenceRef).all {
            it.isNotBlank() && it.length <= 2048
        })
        require(listOfNotNull(inputTokens, outputTokens, totalTokens).all { it >= 0 })
        require((credits == null) == (creditUnit == null))
        require(credits == null || (credits.signum() >= 0 && credits.precision() <= 30 && credits.scale() in 0..12))
    }
}

/** Coverage concerns enumeration of underlying requests, not availability of each metric.
 * An adapter must declare PARTIAL if it sees only some internal requests. */
data class UsageReport(
    val coverage: UsageCoverage = UsageCoverage.UNKNOWN,
    val requests: List<RequestUsage> = emptyList()
) {
    init {
        require(requests.size <= 1000)
        require(coverage != UsageCoverage.UNKNOWN || requests.isEmpty())
        require(requests.map { it.provider to it.requestId }.distinct().size == requests.size)
    }
}

data class UsageRecord(val dispatchId: String, val revision: Long, val role: Role,
                       val runnerId: String?, val outcome: DispatchOutcome,
                       val report: UsageReport = UsageReport())

/** Separate units and providers. These are known subtotals, never inferred bills. */
data class KnownUsage(val provider: String, val model: String?, val unit: String,
                      val amount: BigDecimal, val measuredRequests: Int)

fun List<UsageRecord>.knownUsage(): List<KnownUsage> {
    data class Key(val provider: String, val model: String?, val unit: String)
    val values = linkedMapOf<Key, Pair<BigDecimal, Int>>()
    // Replayed identical receipts must not double count; conflicting receipts
    // are excluded from subtotals and remain visible in the raw ledger.
    val requests = flatMap { it.report.requests }.groupBy { it.provider to it.requestId }
    for (group in requests.values) {
        val request = group.distinct().singleOrNull() ?: continue
        fun add(unit: String, amount: BigDecimal?) {
            if (amount == null) return
            val key = Key(request.provider, request.model, unit)
            val (prior, count) = values[key] ?: (BigDecimal.ZERO to 0)
            values[key] = (prior + amount) to (count + 1)
        }
        add("input_tokens", request.inputTokens?.toBigDecimal())
        add("output_tokens", request.outputTokens?.toBigDecimal())
        add("total_tokens", request.totalTokens?.toBigDecimal())
        request.creditUnit?.let { add("credits:$it", request.credits) }
    }
    return values.map { (key, value) ->
        KnownUsage(key.provider, key.model, key.unit, value.first, value.second)
    }
}

fun List<UsageRecord>.conflictingReceipts(): Int =
    flatMap { it.report.requests }.groupBy { it.provider to it.requestId }
        .values.count { it.distinct().size > 1 }

internal fun Snapshot.recordUsage(claim: Claim, outcome: DispatchOutcome,
                                  report: UsageReport = UsageReport()): Snapshot {
    val record = UsageRecord(claim.id, claim.revision, claim.participant.role, claim.runnerId,
        outcome, report.copy(requests = report.requests.toList()))
    return copy(usage = usage.filterNot { it.dispatchId == claim.id } + record)
}

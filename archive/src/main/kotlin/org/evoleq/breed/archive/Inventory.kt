package org.evoleq.breed.archive

import java.nio.file.Path

enum class Classification { REAL, SYNTHETIC, HISTORICAL_COPY, EXAMPLE, UNKNOWN }

/** Classification is an explicit local operator rule, never an inference from a folder name. */
data class SearchRoot(
    val path: Path,
    val priority: Int = 0,
    val classification: Classification = Classification.UNKNOWN,
    val reason: String = "No operator classification"
)

data class InventoryLimits(
    val depth: Int = 12,
    val entries: Int = 10_000,
    val fileBytes: Long = 64L * 1024 * 1024,
    val totalBytes: Long = 256L * 1024 * 1024,
    val configBytes: Int = 65_536
) {
    init {
        require(depth in 0..64 && entries in 1..1_000_000)
        require(fileBytes in 1..1_073_741_824 && totalBytes in 1..8_589_934_592)
        require(configBytes in 1..1_048_576)
    }
}

data class InventoryRequest(
    val roots: List<SearchRoot>,
    val configurationNames: Set<String> = setOf("pilot.properties"),
    val evidenceNames: Set<String> = emptySet(),
    val limits: InventoryLimits = InventoryLimits()
) {
    init {
        require(roots.isNotEmpty() && roots.size <= 100)
        require(configurationNames.isNotEmpty())
        require((configurationNames + evidenceNames).all {
            it.isNotBlank() && it !in setOf(".", "..", "mission.lock", "mission.bin") &&
                '/' !in it && '\\' !in it && ':' !in it
        })
        require(configurationNames.intersect(evidenceNames).isEmpty())
    }
}

enum class GapCode {
    SAFE_ACCESS_UNAVAILABLE, MISSING, UNSAFE_PATH, NOT_REGULAR, UNREADABLE, CHANGED,
    ENTRY_LIMIT, DEPTH_LIMIT, BYTE_LIMIT, INVALID_CONFIGURATION, OUTSIDE_ROOTS,
    UNKNOWN_CLASSIFICATION, UNKNOWN_ACTIVITY, JOURNAL_NOT_VALIDATED, ORPHAN_JOURNAL,
    EVIDENCE_NOT_REVIEWED
}

data class InventoryGap(val path: Path, val code: GapCode)
data class FileObservation(val path: Path, val bytes: Long, val sha256: String, val format: String? = null)
data class MissionObservation(
    val source: Path,
    val root: SearchRoot,
    val project: String?,
    val mission: String?,
    val runtime: Path?,
    val journal: FileObservation?
)

/** Observations only: no consistent snapshot, activity claim, import, or secret clearance. */
data class InventoryReport(
    val missions: List<MissionObservation>,
    val files: List<FileObservation>,
    val gaps: List<InventoryGap>,
    val visitedEntries: Int,
    val readBytes: Long
) {
    fun duplicateContents(): Map<String, List<FileObservation>> = files.distinctBy { it.path }
        .groupBy { it.sha256 }.filterValues { it.size > 1 }
}

/** Carries a fixed code only; source exceptions must never become console output. */
class InventoryFailure(val code: GapCode) : Exception(code.name)

package org.evoleq.breed.archive

import java.io.DataInputStream
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributeView
import java.util.Properties

/** Local, read-only inventory. No store, execution, destination, or networking capability. */
class InventoryScanner internal constructor(private val beforeOpen: (Path) -> Unit) {
    constructor() : this({})

    fun inventory(request: InventoryRequest): InventoryReport = Scan(request, beforeOpen).run()
}

private data class Candidate(val path: Path, val root: SearchRoot)

private class Scan(private val request: InventoryRequest, private val beforeOpen: (Path) -> Unit) {
    private val roots = request.roots.map { it.copy(path = it.path.toAbsolutePath().normalize()) }
        .sortedByDescending { it.priority }
    private val gaps = mutableListOf<InventoryGap>()
    private val files = linkedMapOf<Path, FileObservation>()
    private val failedReads = mutableSetOf<Path>()
    private var entries = 0
    private var bytes = 0L

    fun run(): InventoryReport {
        val candidates = roots.flatMap(::discover)
        val missions = mutableListOf<MissionObservation>()
        // Complete the selected reads of a higher-priority root before lower-priority contents.
        for ((_, sources) in candidates.groupBy { it.root }) {
            sources.filter { it.path.fileName.toString() in request.configurationNames }.forEach {
                missions.add(inspectMission(it))
            }
            sources.filter { it.path.fileName.toString() == "mission.bin" }.forEach { observe(it.path) }
            sources.filter { it.path.fileName.toString() in request.evidenceNames }.forEach {
                observe(it.path)
                gap(it.path, GapCode.EVIDENCE_NOT_REVIEWED)
            }
        }
        val referenced = missions.mapNotNull { it.runtime?.resolve("mission.bin") }.toSet()
        for (candidate in candidates.filter { it.path.fileName.toString() == "mission.bin" }) {
            if (candidate.path !in referenced) gap(candidate.path, GapCode.ORPHAN_JOURNAL)
        }
        return InventoryReport(missions, files.values.toList(), gaps.distinct(), entries, bytes)
    }

    private fun gap(path: Path, code: GapCode) { gaps.add(InventoryGap(path, code)) }

    private fun discover(root: SearchRoot): List<Candidate> {
        val found = mutableListOf<Candidate>()
        return try {
            secureDirectory(root.path) { directory ->
                fun walk(dir: SecureDirectoryStream<Path>, path: Path, depth: Int) {
                    val iterator = dir.iterator()
                    while (iterator.hasNext()) {
                        if (entries >= request.limits.entries) { gap(path, GapCode.ENTRY_LIMIT); break }
                        val name = iterator.next().fileName
                        val entry = path.resolve(name)
                        entries++
                        try {
                            val view = dir.getFileAttributeView(name, BasicFileAttributeView::class.java,
                                LinkOption.NOFOLLOW_LINKS)
                            val attrs = view.readAttributes()
                            when {
                                attrs.isSymbolicLink || attrs.isOther -> gap(entry, GapCode.UNSAFE_PATH)
                                attrs.isDirectory -> {
                                    val key = attrs.fileKey()
                                        ?: throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
                                    if (depth >= request.limits.depth) gap(entry, GapCode.DEPTH_LIMIT)
                                    else dir.newDirectoryStream(name, LinkOption.NOFOLLOW_LINKS).use { child ->
                                        val opened = child.getFileAttributeView(BasicFileAttributeView::class.java)
                                            .readAttributes()
                                        if (opened.fileKey() != key) throw InventoryFailure(GapCode.CHANGED)
                                        walk(child, entry, depth + 1)
                                        if (view.readAttributes().fileKey() != key)
                                            throw InventoryFailure(GapCode.CHANGED)
                                    }
                                }
                                attrs.isRegularFile && (name.toString() in request.configurationNames ||
                                    name.toString() in request.evidenceNames || name.toString() == "mission.bin") ->
                                    found.add(Candidate(entry, root))
                                !attrs.isRegularFile -> gap(entry, GapCode.NOT_REGULAR)
                            }
                        } catch (error: Exception) { gap(entry, fixedFailure(error).code) }
                    }
                }
                walk(directory, root.path, 0)
            }
            found
        } catch (error: Exception) {
            gap(root.path, fixedFailure(error).code)
            emptyList()
        }
    }

    private fun inspectMission(candidate: Candidate): MissionObservation {
        val path = candidate.path
        gap(path, GapCode.UNKNOWN_ACTIVITY)
        if (candidate.root.classification == Classification.UNKNOWN) gap(path, GapCode.UNKNOWN_CLASSIFICATION)
        var project: String? = null
        var mission: String? = null
        var runtime: Path? = null
        var journal: FileObservation? = null
        try {
            val config = read(path, request.limits.configBytes.toLong(), request.limits.configBytes)
            val properties = Properties().apply { config.prefix.inputStream().reader(Charsets.UTF_8).use(::load) }
            fun value(key: String) = properties.getProperty(key)?.takeIf { it.isNotBlank() && it.length <= 256 }
            project = value("project")
            mission = value("mission")
            val declaredRuntime = properties.getProperty("runtimeDirectory")?.takeIf { it.isNotBlank() }
            if (project == null || mission == null || declaredRuntime == null)
                throw InventoryFailure(GapCode.INVALID_CONFIGURATION)
            runtime = path.parent.resolve(declaredRuntime).normalize()
            if (roots.none { runtime.startsWith(it.path) }) gap(runtime, GapCode.OUTSIDE_ROOTS)
            else journal = observe(runtime.resolve("mission.bin"))
        } catch (error: Exception) {
            gap(path, if (error is InventoryFailure) error.code else GapCode.INVALID_CONFIGURATION)
        }
        return MissionObservation(path, candidate.root, project, mission, runtime, journal)
    }

    private fun read(path: Path, limit: Long, retain: Int): ReadFile {
        val remaining = request.limits.totalBytes - bytes
        if (remaining <= 0) throw InventoryFailure(GapCode.BYTE_LIMIT)
        return readRegular(path, minOf(limit, remaining), retain, { n -> bytes += n }, beforeOpen)
    }

    private fun observe(path: Path): FileObservation? {
        files[path]?.let { return it }
        if (path in failedReads) return null
        return try {
            val file = read(path, request.limits.fileBytes, 128)
            val format = if (path.fileName.toString() == "mission.bin") {
                gap(path, GapCode.JOURNAL_NOT_VALIDATED)
                runCatching { DataInputStream(file.prefix.inputStream()).readUTF() }
                    .getOrNull()?.takeIf { it in (1..8).map { version -> "breed-mission-$version" } +
                        listOf("breed-managed-journal-1", "breed-managed-journal-2") }
            } else null
            file.observation.copy(format = format).also { files[path] = it }
        } catch (error: Exception) {
            failedReads.add(path)
            gap(path, fixedFailure(error).code)
            null
        }
    }
}

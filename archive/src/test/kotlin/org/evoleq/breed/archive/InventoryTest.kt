package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties

// Every source below is invented here. No host paths, environment defaults, journals or credentials.
private fun fixture(test: (Path) -> Unit) {
    val root = Files.createTempDirectory("breed77-synthetic-inventory-")
    try { test(root) } finally { root.toFile().deleteRecursively() }
}

private fun journal(directory: Path, content: String = "invented-revision-one"): Path {
    Files.createDirectories(directory)
    val bytes = ByteArrayOutputStream().also { stream ->
        DataOutputStream(stream).use { it.writeUTF("breed-mission-8"); it.writeUTF(content) }
    }.toByteArray()
    return directory.resolve("mission.bin").also { Files.write(it, bytes) }
}

private fun config(directory: Path, runtime: String = "state", mission: String = "invented"): Path {
    Files.createDirectories(directory)
    return directory.resolve("pilot.properties").also {
        Files.writeString(it, "project=synthetic-project\nmission=$mission\nruntimeDirectory=$runtime\n")
    }
}

private fun inventory(root: Path, limits: InventoryLimits = InventoryLimits()) =
    InventoryScanner().inventory(InventoryRequest(listOf(SearchRoot(root)), limits = limits))

private fun preservesSourcesAndResolvesProperties() = fixture { root ->
    val source = Files.createDirectory(root.resolve("source"))
    val cfg = config(source)
    Files.writeString(cfg, "project=synthetic\\u002dproject\nmission=invented\\\n  -continued\nruntimeDirectory=state\\ space\n")
    val bin = journal(source.resolve("state space"))
    val beforeConfig = Files.readAllBytes(cfg)
    val beforeJournal = Files.readAllBytes(bin)
    val report = inventory(source)
    val mission = report.missions.single()
    check(mission.project == "synthetic-project" && mission.mission == "invented-continued")
    check(mission.runtime == bin.parent && mission.journal?.format == "breed-mission-8")
    check(report.gaps.any { it.code == GapCode.UNKNOWN_ACTIVITY })
    check(report.gaps.any { it.code == GapCode.JOURNAL_NOT_VALIDATED })
    check(beforeConfig.contentEquals(Files.readAllBytes(cfg)))
    check(beforeJournal.contentEquals(Files.readAllBytes(bin)))
    check(!Files.exists(bin.parent.resolve("mission.lock")))
}

private fun preservesDuplicateProvenanceAndDifferentContents() = fixture { root ->
    for (name in listOf("one", "copy", "new")) {
        config(root.resolve(name))
        journal(root.resolve("$name/state"), if (name == "new") "invented-revision-two" else "invented-revision-one")
    }
    val report = inventory(root)
    check(report.missions.size == 3 && report.files.size == 3)
    check(report.duplicateContents().values.single().size == 2)
    check(report.files.map { it.sha256 }.toSet().size == 2)
    check(report.gaps.none { it.code == GapCode.ORPHAN_JOURNAL })
}

private fun missingMalformedOrphanAndEvidenceAreVisible() = fixture { root ->
    config(root.resolve("missing"))
    Files.createDirectory(root.resolve("malformed"))
    Files.writeString(root.resolve("malformed/pilot.properties"), "project=bad\\uXXZZ\n")
    journal(root.resolve("orphan"))
    Files.writeString(root.resolve("review.txt"), "invented text containing FAKE_TOKEN_NEVER_VALID")
    val report = InventoryScanner().inventory(InventoryRequest(listOf(SearchRoot(root)), evidenceNames = setOf("review.txt")))
    check(report.missions.size == 2)
    check(report.gaps.map { it.code }.containsAll(listOf(GapCode.MISSING, GapCode.INVALID_CONFIGURATION,
        GapCode.ORPHAN_JOURNAL, GapCode.UNKNOWN_CLASSIFICATION, GapCode.EVIDENCE_NOT_REVIEWED)))
    check(report.files.any { it.path.fileName.toString() == "review.txt" })
    val rendered = inventoryProperties(report, InventoryRequest(listOf(SearchRoot(root)))).toString()
    check("FAKE_TOKEN_NEVER_VALID" !in rendered && "bad\\uXXZZ" !in rendered)
}

private fun explicitClassificationAndPriority() = fixture { root ->
    val normal = Files.createDirectory(root.resolve("normal"))
    val temporary = Files.createDirectory(root.resolve("temporary"))
    config(normal); config(temporary)
    val report = InventoryScanner().inventory(InventoryRequest(listOf(
        SearchRoot(normal), SearchRoot(temporary, 100, Classification.SYNTHETIC, "Invented test fixture")
    )))
    check(report.missions.first().root.path == temporary)
    check(report.missions.first().root.classification == Classification.SYNTHETIC)
    check(report.missions.last().root.classification == Classification.UNKNOWN)
}

private fun runtimeNeedsItsOwnAuthorizedRoot() = fixture { root ->
    val source = Files.createDirectory(root.resolve("source"))
    val external = Files.createDirectory(root.resolve("external"))
    config(source, "../external")
    journal(external)
    val denied = inventory(source)
    check(denied.missions.single().journal == null && denied.files.isEmpty())
    check(denied.gaps.any { it.code == GapCode.OUTSIDE_ROOTS })
    val allowed = InventoryScanner().inventory(InventoryRequest(listOf(SearchRoot(source), SearchRoot(external))))
    check(allowed.missions.single().journal != null)
}

private fun priorityAlsoProtectsVolatileContentBudget() = fixture { root ->
    val temporary = Files.createDirectory(root.resolve("temporary"))
    val normal = Files.createDirectory(root.resolve("normal"))
    val bin = journal(temporary)
    config(normal)
    val report = InventoryScanner().inventory(InventoryRequest(listOf(SearchRoot(normal),
        SearchRoot(temporary, 100)), limits = InventoryLimits(totalBytes = Files.size(bin))))
    check(report.files.single().path == bin)
    check(report.gaps.any { it.path == normal.resolve("pilot.properties") && it.code == GapCode.BYTE_LIMIT })
}

private fun linkedAncestorsAndLeafAreNeverRead() = fixture { root ->
    val source = Files.createDirectory(root.resolve("source"))
    val outside = Files.createDirectory(root.resolve("outside"))
    config(outside); journal(outside.resolve("state"))
    Files.createSymbolicLink(source.resolve("linked"), outside)
    Files.createSymbolicLink(source.resolve("mission.bin"), outside.resolve("state/mission.bin"))
    val opened = mutableListOf<Path>()
    val report = InventoryScanner { opened.add(it) }.inventory(InventoryRequest(listOf(SearchRoot(source))))
    check(opened.isEmpty() && report.files.isEmpty() && report.missions.isEmpty())
    check(report.gaps.all { it.code == GapCode.UNSAFE_PATH })
    val ancestor = inventory(source.resolve("linked"))
    check(ancestor.files.isEmpty() && ancestor.gaps.any { it.code == GapCode.UNSAFE_PATH })
}

private fun replacedJournalIsNotRetriedWithinInventory() = fixture { root ->
    config(root)
    val bin = journal(root.resolve("state"))
    var changed = false
    val report = InventoryScanner { path ->
        if (path == bin && !changed) {
            changed = true
            Files.move(bin, bin.resolveSibling("old.bin"))
            journal(bin.parent, "invented-replacement")
        }
    }.inventory(InventoryRequest(listOf(SearchRoot(root))))
    check(changed && report.files.none { it.path == bin })
    check(report.gaps.any { it.path == bin && it.code == GapCode.CHANGED })
}

private fun replacedLeafCannotEscapeThroughSymlink() = fixture { root ->
    val source = Files.createDirectory(root.resolve("source"))
    config(source)
    val bin = journal(source.resolve("state"))
    val outside = journal(root.resolve("outside"), "invented-outside")
    var attempted = false
    val report = InventoryScanner { path ->
        if (path == bin && !attempted) {
            attempted = true
            Files.delete(bin)
            Files.createSymbolicLink(bin, outside)
        }
    }.inventory(InventoryRequest(listOf(SearchRoot(source))))
    check(attempted && report.files.isEmpty())
    check(report.gaps.any { it.path == bin && it.code == GapCode.UNSAFE_PATH })
}

private fun exchangedAncestorStaysBoundToAuthorizedHandle() = fixture { root ->
    val source = Files.createDirectory(root.resolve("source"))
    config(source)
    val bin = journal(source.resolve("state"))
    journal(root.resolve("outside/state"), "invented-outside")
    var changed = false
    val report = InventoryScanner { path ->
        if (path == bin && !changed) {
            changed = true
            Files.move(source, root.resolve("old-source"))
            Files.createSymbolicLink(source, root.resolve("outside"))
        }
    }.inventory(InventoryRequest(listOf(SearchRoot(source))))
    check(changed && report.files.isEmpty())
    check(report.gaps.any { it.path == bin && it.code == GapCode.CHANGED })
}

private fun deniedReadRemainsAnExplicitGapWithoutRawDiagnostic() = fixture { root ->
    config(root)
    val bin = journal(root.resolve("state"))
    val report = InventoryScanner { path ->
        if (path == bin) throw AccessDeniedException("INVENTED_PRIVATE_PATH_NEVER_PRINT")
    }.inventory(InventoryRequest(listOf(SearchRoot(root))))
    check(report.files.isEmpty() && report.gaps.any { it.path == bin && it.code == GapCode.UNREADABLE })
    check("INVENTED_PRIVATE_PATH_NEVER_PRINT" !in inventoryProperties(report,
        InventoryRequest(listOf(SearchRoot(root)))).toString())
}

private fun limitsAndMissingRootsHaveExplicitGaps() = fixture { root ->
    config(root)
    journal(root.resolve("deep/state"))
    check(inventory(root, InventoryLimits(depth = 0)).gaps.any { it.code == GapCode.DEPTH_LIMIT })
    check(inventory(root, InventoryLimits(entries = 1)).gaps.any { it.code == GapCode.ENTRY_LIMIT })
    check(inventory(root, InventoryLimits(fileBytes = 1)).gaps.any { it.code == GapCode.BYTE_LIMIT })
    check(inventory(root, InventoryLimits(totalBytes = 1)).gaps.any { it.code == GapCode.BYTE_LIMIT })
    check(inventory(root.resolve("missing")).gaps.single().code == GapCode.MISSING)
}

private fun unsupportedProviderFailsBeforeContentOpen() = fixture { root ->
    val uri = java.net.URI.create("jar:" + root.resolve("invented.zip").toUri())
    FileSystems.newFileSystem(uri, mapOf("create" to "true")).use { zip ->
        val source = zip.getPath("/source")
        Files.createDirectory(source)
        Files.writeString(source.resolve("pilot.properties"), "invented fixture")
        var opened = false
        val report = InventoryScanner { opened = true }.inventory(InventoryRequest(listOf(SearchRoot(source))))
        check(!opened && report.missions.isEmpty() && report.files.isEmpty())
        check(report.gaps.single().code == GapCode.SAFE_ACCESS_UNAVAILABLE)
    }
}

private fun configurationIsStrictAndDestinationIsInert() = fixture { root ->
    val settings = Properties().apply {
        load("schema=1\nroots=1\nroot.1.path=source\ndestination.path=not-created\n".reader())
    }
    val config = InventoryConfiguration.from(settings, root)
    check(config.request.roots.single().path == root.resolve("source"))
    check(config.destination == root.resolve("not-created") && !Files.exists(config.destination))
    for ((key, value) in listOf("schema" to "2", "maxDepth" to "4294967296", "roots" to "0",
        "unexpectedSecret" to "FAKE_SECRET", "root.1.classification" to "REAL")) {
        val invalid = Properties().apply { putAll(settings); setProperty(key, value) }
        check(runCatching { InventoryConfiguration.from(invalid, root) }.exceptionOrNull() is InventoryFailure)
    }
}

private fun privateReportsAreCreateOnlyAndNotRawCopies() = fixture { root ->
    val source = Files.createDirectory(root.resolve("source"))
    val reports = Files.createDirectory(root.resolve("reports"), PosixFilePermissions.asFileAttribute(
        PosixFilePermissions.fromString("rwx------")))
    config(source); journal(source.resolve("state"))
    val request = InventoryRequest(listOf(SearchRoot(source)))
    val report = InventoryScanner().inventory(request)
    validateLocalReport(reports, request)
    writeLocalReport(reports, report, request)
    val file = reports.resolve("inventory.properties")
    check(Files.getPosixFilePermissions(file) == PosixFilePermissions.fromString("rw-------"))
    val before = Files.readAllBytes(file)
    val hash = java.security.MessageDigest.getInstance("SHA-256").digest(before).joinToString("") { "%02x".format(it) }
    check(Files.readString(reports.resolve("inventory.complete")).trim() == hash)
    check(runCatching { writeLocalReport(reports, report, request) }.isFailure)
    check(before.contentEquals(Files.readAllBytes(file)))
    check(runCatching { writeLocalReport(source, report, request) }.isFailure)
    Files.setPosixFilePermissions(reports, PosixFilePermissions.fromString("rwxr-xr-x"))
    check(runCatching { writeLocalReport(reports, report, request) }.isFailure)
}

fun main() {
    val checks = listOf(::preservesSourcesAndResolvesProperties, ::preservesDuplicateProvenanceAndDifferentContents,
        ::missingMalformedOrphanAndEvidenceAreVisible, ::explicitClassificationAndPriority,
        ::runtimeNeedsItsOwnAuthorizedRoot, ::priorityAlsoProtectsVolatileContentBudget,
        ::linkedAncestorsAndLeafAreNeverRead,
        ::replacedJournalIsNotRetriedWithinInventory, ::replacedLeafCannotEscapeThroughSymlink,
        ::exchangedAncestorStaysBoundToAuthorizedHandle, ::deniedReadRemainsAnExplicitGapWithoutRawDiagnostic,
        ::limitsAndMissingRootsHaveExplicitGaps, ::unsupportedProviderFailsBeforeContentOpen,
        ::configurationIsStrictAndDestinationIsInert, ::privateReportsAreCreateOnlyAndNotRawCopies)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS archive: ${checks.size} focused synthetic scenarios")
}

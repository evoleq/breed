package org.evoleq.breed.versions

import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private class PackagingFixture : AutoCloseable {
    val root = Files.createTempDirectory("breed78-invented-packaging-")
    val source = Files.createDirectory(root.resolve("source"))
    val report = Files.createDirectory(root.resolve("report"), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    init {
        Files.createDirectory(source.resolve("bin")); Files.createDirectory(source.resolve("lib"))
        Files.writeString(source.resolve("bin/pilot"), "Invented shell bytes NEVER EXECUTE")
        Files.setPosixFilePermissions(source.resolve("bin/pilot"), PosixFilePermissions.fromString("rwx------"))
        Files.writeString(source.resolve("bin/pilot.bat"), "Invented bat bytes NEVER EXECUTE")
        (pilotComponents + "versions").forEach { module -> fakeJar(source.resolve("lib/$module-0.1.jar"), expectedClasses[module].orEmpty()) }
    }
    override fun close() { root.toFile().deleteRecursively() }
}
internal val expectedClasses = mapOf(
    "versions" to listOf("org/evoleq/breed/versions/ManagedControl.class", "org/evoleq/breed/versions/ManagedTransitionController.class"),
    "runner" to listOf("org/evoleq/breed/runner/ManagedTransitionSource.class"),
    "archive" to listOf("org/evoleq/breed/archive/ArchiveProvenance.class", "org/evoleq/breed/archive/ProvenanceReporter.class",
        "org/evoleq/breed/archive/ManagedCaptureHistory.class", "org/evoleq/breed/archive/ManagedTransitionArchive.class", "org/evoleq/breed/archive/InventoryScanner.class", "org/evoleq/breed/archive/RescueService.class", "org/evoleq/breed/archive/RestoreService.class"),
    "archive-runner" to listOf("org/evoleq/breed/archive/runner/ManagedMissionFactory.class"),
    "pilot" to listOf("org/evoleq/breed/pilot/ManagedPilotTransitions.class", "org/evoleq/breed/pilot/ManagedPilotProvenance.class"))
private fun fakeJar(path: Path, classes: List<String>) {
    ZipOutputStream(Files.newOutputStream(path)).use { zip -> classes.forEach { zip.putNextEntry(ZipEntry(it)); zip.write("Invented nonclass bytes".toByteArray()); zip.closeEntry() } }
}
internal fun checkClasses(distribution: Path, expected: Map<String, List<String>>) {
    val jars = Files.list(distribution.resolve("lib")).use { it.toList() }
    require(jars.size in 1..4096)
    expected.forEach { (module, classes) ->
        val file = jars.single { it.fileName.toString().matches(Regex("${Regex.escape(module)}-[0-9].*\\.jar")) }
        JarFile(file.toFile()).use { jar -> classes.forEach { require(jar.getJarEntry(it) != null) } }
    }
}
private fun describeSwitchRoutesOnlyMetadataAndPreservesEarlierProfiles() = PackagingFixture().use { f ->
    for ((command, profile) in listOf("describe" to ReleaseProfile.LEGACY, "describe-managed" to ReleaseProfile.MANAGED_LOCAL, "describe-switch" to ReleaseProfile.MANAGED_SWITCH)) {
        val report = Files.createDirectory(f.root.resolve(command), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        val args = arrayOf(command, "--source", f.source.toString(), "--commit", "a".repeat(40), "--label", "invented", "--os", "LINUX", "--arch", "AMD64", "--report", report.toString())
        check(releaseCommand(args, ReleaseService(true)) == 0)
        val manifest = ReleaseManifest.parse(Files.readAllBytes(report.resolve("release.manifest")))
        check(manifest.profile == profile && Files.readString(report.resolve("release.sha256")).trim() == manifest.id)
        val expected = ReleaseService(true).describe(f.source, manifest.metadata, profile = profile)
        check(manifest.encode().contentEquals(expected.encode()))
        check(releaseCommand(args, ReleaseService(true)) != 0) // Create-only report, no metadata rewrite.
    }
    check(!Files.exists(f.root.resolve("mission.bin")) && !Files.exists(f.root.resolve("default")))
}
private fun fakeClassAndPayloadClosureRejectMissingEntries() = PackagingFixture().use { f ->
    checkClasses(f.source, expectedClasses)
    fakeJar(f.source.resolve("lib/archive-0.1.jar"), emptyList())
    check(runCatching { checkClasses(f.source, expectedClasses) }.isFailure)
    Files.delete(f.source.resolve("lib/versions-0.1.jar"))
    check(runCatching { ReleaseService(true).describe(f.source, ReleaseMetadata("a".repeat(40), "invented", ReleaseOs.LINUX, ReleaseArch.AMD64), profile = ReleaseProfile.MANAGED_SWITCH) }.isFailure)
}
private fun exactDockerSourceCopyAndQuietPortableLaunchers(root: Path) {
    // Tracked Source files only, no Docker executable/context build or script invocation.
    val text = Files.readString(root.resolve("Dockerfile"))
    val needed = setOf("archive", "archive-runner", "versions")
    fun hasClosure(source: String) = needed.all { "COPY $it $it\n" in source }
    check(hasClosure(text))
    val predecessor = text.lines().filterNot { line -> needed.any { line == "COPY $it $it" } }.joinToString("\n")
    check(!hasClosure(predecessor))
    check("RUN gradle --no-daemon :mcp:installDist :pilot:installDist" in text)
    val sh = Files.readString(root.resolve("versions/src/dist/bin/breed-versions"))
    val ps = Files.readString(root.resolve("versions/src/dist/bin/breed-versions.ps1"))
    check("org.evoleq.breed.versions.MainKt" in sh && "org.evoleq.breed.versions.MainKt" in ps)
    check("\"\$@\"" in sh && "@args" in ps && "/dev/null" in sh && "\$null" in ps)
    check(!Files.exists(root.resolve("versions/src/dist/bin/breed-versions.sh")))
}
fun main(args: Array<String>) {
    describeSwitchRoutesOnlyMetadataAndPreservesEarlierProfiles(); println("PASS describeSwitchRoutesOnlyMetadataAndPreservesEarlierProfiles")
    fakeClassAndPayloadClosureRejectMissingEntries(); println("PASS fakeClassAndPayloadClosureRejectMissingEntries")
    exactDockerSourceCopyAndQuietPortableLaunchers(Path.of(args.single())); println("PASS exactDockerSourceCopyAndQuietPortableLaunchers")
    println("PASS P5 packaging: 3 invented/source-only groups; no launcher/image/CLI-bootstrap/native proof")
}

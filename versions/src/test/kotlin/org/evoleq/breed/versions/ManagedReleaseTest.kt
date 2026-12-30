package org.evoleq.breed.versions

import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

/** Fake distribution bytes only. No script/jar/classpath is executed. */
private class ManagedReleaseFixture : AutoCloseable {
    val root = Files.createTempDirectory("breed78-invented-profile2-")
    val source = Files.createDirectory(root.resolve("source"), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val catalog = Files.createDirectory(root.resolve("catalog"), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val id = UUID.randomUUID()
    val config = ReleaseCatalog(catalog, id, true)
    val service = ReleaseService(true)
    val metadata = ReleaseMetadata("a".repeat(40), "invented-managed", ReleaseOs.LINUX,
        if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) ReleaseArch.ARM64 else ReleaseArch.AMD64)
    init {
        Files.writeString(catalog.resolve(".breed-versions-id"), "$id\n")
        Files.createDirectory(source.resolve("bin")); Files.createDirectory(source.resolve("lib"))
        Files.writeString(source.resolve("bin/pilot"), "Invented script, NEVER EXECUTE")
        Files.setPosixFilePermissions(source.resolve("bin/pilot"), PosixFilePermissions.fromString("rwx------"))
        Files.writeString(source.resolve("bin/pilot.bat"), "Invented Windows fixture, NEVER EXECUTE")
        for (c in pilotComponents + "versions") Files.writeString(source.resolve("lib/$c-0.1.jar"), "Invented $c jar bytes")
    }
    fun manifest() = service.describe(source, metadata, profile = ReleaseProfile.MANAGED_LOCAL)
    override fun close() {
        Files.walk(root).use { all -> all.toList().forEach { Files.setPosixFilePermissions(it, PosixFilePermissions.fromString(if (Files.isDirectory(it)) "rwx------" else "rw-------")) } }
        root.toFile().deleteRecursively()
    }
}
private fun managedProfileRoundtripCannotRelabelLegacyManifest() = ManagedReleaseFixture().use { f ->
    val switch = f.service.describe(f.source, f.metadata, profile = ReleaseProfile.MANAGED_SWITCH)
    check(ReleaseManifest.parse(switch.encode()).profile == ReleaseProfile.MANAGED_SWITCH)
    val managed = f.manifest(); check(managed.id != switch.id)
    check(runCatching { ReleaseManifest.parse(switch.encode().toString(Charsets.US_ASCII).replace("manifest-3", "manifest-2").toByteArray()) }.isFailure)
    val legacy = f.service.describe(f.source, f.metadata)
    check(managed.profile == ReleaseProfile.MANAGED_LOCAL && managed.id != legacy.id)
    check(ReleaseManifest.parse(managed.encode()).encode().contentEquals(managed.encode()))
    check(ReleaseManifest.parse(legacy.encode()).profile == ReleaseProfile.LEGACY)
    val text = managed.encode().toString(Charsets.US_ASCII)
    for (bad in listOf(text.replace("managed-admission-v1,", ""), text.replace("managed-envelope-v1", "unknown"), text.replace("manifest-2", "manifest-1")))
        check(runCatching { ReleaseManifest.parse(bad.toByteArray()) }.isFailure)
}
private fun managedProfileRequiresActualVersionsPayloadClosure() = ManagedReleaseFixture().use { f ->
    Files.delete(f.source.resolve("lib/versions-0.1.jar"))
    check(runCatching { f.manifest() }.isFailure)
    check(runCatching { f.service.describe(f.source, f.metadata, profile = ReleaseProfile.MANAGED_SWITCH) }.isFailure)
    check(f.service.describe(f.source, f.metadata).profile == ReleaseProfile.LEGACY)
}
private fun managedInstallAndFullVerifyPreserveOriginalPayloadIdentity() = ManagedReleaseFixture().use { f ->
    val manifest = f.manifest()
    f.service.install(f.source, manifest.encode(), manifest.id, f.config)
    check(f.service.manifest(f.config, manifest.id).encode().contentEquals(manifest.encode()))
    val authority = CatalogReleaseAuthority(f.service, f.config, emptySet())
    check(runCatching { authority.verify(manifest.id, false) }.isFailure)
    // Synthetic catalog uses disposable capability; production cannot treat it as an attested executing image.
    check(runCatching { CatalogReleaseAuthority(f.service, f.config, setOf(manifest.id)).verify(manifest.id, true) }.isFailure)
}
private fun metadataPublicationHasBoundedScratchAndDoesNotWeakenLinkExclusion() = ManagedReleaseFixture().use { f ->
    val path = f.root.resolve("record")
    ManagedFiles.write(f.root.resolve("record.pending-0"), "partial invented bytes".toByteArray())
    ManagedFiles.publish(path, "complete".toByteArray())
    check(ManagedFiles.read(path).contentEquals("complete".toByteArray()))
    check(Files.readString(f.root.resolve("record.pending-0")) == "partial invented bytes")
    val alias = f.root.resolve("foreign-alias"); Files.createLink(alias, path)
    check(runCatching { ManagedFiles.read(path) }.isFailure)
}
private fun windowsHostIsRefusedBeforeManagedRootMutation() = ManagedReleaseFixture().use { f ->
    val original = System.getProperty("os.name")
    try {
        System.setProperty("os.name", "Windows synthetic capability negative")
        check(runCatching { ManagedControl.provision(ManagedRoots(f.source, f.catalog, UUID.randomUUID(), UUID.randomUUID(), true)) }.isFailure)
        check(!Files.exists(f.source.resolve(".breed-managed-control")))
    } finally { System.setProperty("os.name", original) }
}
fun main() {
    val checks = listOf(::managedProfileRoundtripCannotRelabelLegacyManifest, ::managedProfileRequiresActualVersionsPayloadClosure,
        ::managedInstallAndFullVerifyPreserveOriginalPayloadIdentity, ::metadataPublicationHasBoundedScratchAndDoesNotWeakenLinkExclusion,
        ::windowsHostIsRefusedBeforeManagedRootMutation)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS managed release: ${checks.size} invented component scenarios; no release/app/provider/E2E")
}

package org.evoleq.breed.versions

import java.nio.file.Files
import java.nio.file.Path

/** Code artifacts from named local Gradle outputs only. No installation/import/launcher/real mission. */
fun main(args: Array<String>) {
    val root = Path.of(args[0]); val commit = args[1]
    require(commit.matches(Regex("[0-9a-f]{40}")))
    val pilot = root.resolve("pilot/build/install/pilot")
    check(Files.isRegularFile(pilot.resolve("bin/pilot")) && Files.isRegularFile(pilot.resolve("bin/pilot.bat")))
    checkClasses(pilot, expectedClasses)
    val os = ReleaseOs.LINUX
    val arch = if (System.getProperty("os.arch") in listOf("arm64", "aarch64")) ReleaseArch.ARM64 else ReleaseArch.AMD64
    val manifest = ReleaseService().describe(pilot, ReleaseMetadata(commit, "local-source-closure-only", os, arch), profile = ReleaseProfile.MANAGED_SWITCH)
    check(manifest.profile == ReleaseProfile.MANAGED_SWITCH && manifest.files.size >= 13)
    val archive = root.resolve("archive-cli/build/install/archive-cli")
    val versions = root.resolve("versions/build/install/versions")
    for ((dir, launcher) in listOf(archive to "breed-archive", versions to "breed-versions")) {
        check(Files.isRegularFile(dir.resolve("bin/$launcher")) && Files.isRegularFile(dir.resolve("bin/$launcher.ps1")))
    }
    checkClasses(archive, mapOf("archive" to expectedClasses.getValue("archive"), "versions" to expectedClasses.getValue("versions")))
    checkClasses(versions, mapOf("versions" to expectedClasses.getValue("versions")))
    println("PASS P5 local built distribution: pilot/archive-cli/versions jars/classes/portable entrypoints and P1 full payload hashing; no launch/import/native proof")
}

import org.gradle.process.CommandLineArgumentProvider

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
    id("org.jetbrains.intellij.platform") version "2.7.1"
}

val localIdePath = providers.gradleProperty("breedLabLocalIdePath").orNull

kotlin { jvmToolchain(21) }

repositories {
    intellijPlatform { defaultRepositories() }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":runner"))
    implementation("org.evoleq.toolkit:toolkit-evolution:0.7.1")
    testImplementation(kotlin("test"))
    testImplementation("org.evoleq.toolkit:toolkit-graph:0.8.0")
    testImplementation("org.evoleq.toolkit:toolkit-graph-json:0.8.0")
    // Align the test consumer explicitly; production keeps Evolution 0.7.1.
    testImplementation("org.evoleq.toolkit:toolkit-evolution:0.8.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    intellijPlatform {
        if (localIdePath == null) intellijIdeaUltimate("2026.3.0.1") else local(localIdePath)
        bundledModule("intellij.platform.jewel.foundation")
        bundledModule("intellij.platform.jewel.ui")
        bundledModule("intellij.platform.jewel.ideLafBridge")
        bundledModule("intellij.libraries.compose.foundation.desktop")
        bundledModule("intellij.libraries.compose.runtime.desktop")
        bundledModule("intellij.libraries.skiko")
        pluginVerifier()
    }
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "263.7307.353"
            untilBuild = "263.7307.353"
        }
    }
    pluginVerification {
        ides {
            if (localIdePath == null) ide(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaUltimate, "2026.3.0.1")
        }
    }
}

tasks.register("recordLabIde") {
    val platform = intellijPlatform.platformPath
    val manifest = layout.buildDirectory.file("lab-ide-path.txt")
    inputs.dir(platform)
    outputs.file(manifest)
    doLast { manifest.get().asFile.writeText(platform.toString() + "\n") }
}

tasks.register<JavaExec>("writeSmokeMission") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "org.evoleq.breed.lab.SmokeMissionKt"
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(providers.gradleProperty("breedLabSmokeProject").get())
    })
}

tasks.register<JavaExec>("runMissionPreview") {
    dependsOn(tasks.testClasses)
    val platform = intellijPlatform.platformPath
    executable = platform.resolve("jbr/bin/java").toString()
    val composePlugin = platform.resolve("plugins/platform-compose-plugin/lib")
    classpath = sourceSets.test.get().runtimeClasspath +
        fileTree(composePlugin) { include("*.jar", "modules/*.jar") } +
        fileTree(platform.resolve("lib")) { include("*.jar", "modules/*.jar") }
    mainClass = "org.evoleq.breed.lab.ui.MissionPreviewKt"
    systemProperty("skiko.library.path", composePlugin.resolve("skiko-awt-runtime-all").toString())
    systemProperty("java.library.path", composePlugin.resolve("skiko-awt-runtime-all").toString())
}

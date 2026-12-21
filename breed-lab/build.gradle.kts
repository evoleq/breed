plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
    id("org.jetbrains.intellij.platform") version "2.7.1"
}

kotlin { jvmToolchain(21) }

repositories {
    intellijPlatform { defaultRepositories() }
}

dependencies {
    implementation(project(":core"))
    testImplementation(kotlin("test"))
    intellijPlatform {
        intellijIdeaCommunity("2025.1.4")
        bundledModule("intellij.platform.jewel.foundation")
        bundledModule("intellij.platform.jewel.ui")
        bundledModule("intellij.platform.jewel.ideLafBridge")
        bundledModule("intellij.libraries.compose.foundation.desktop")
        bundledModule("intellij.libraries.skiko")
        pluginVerifier()
    }
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "251.27812.12"
            untilBuild = "251.27812.12"
        }
    }
    pluginVerification {
        ides { ide(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity, "2025.1.4") }
    }
}

tasks.register("recordLabIde") {
    val platform = intellijPlatform.platformPath
    val manifest = layout.buildDirectory.file("lab-ide-path.txt")
    inputs.dir(platform)
    outputs.file(manifest)
    doLast { manifest.get().asFile.writeText(platform.toString() + "\n") }
}

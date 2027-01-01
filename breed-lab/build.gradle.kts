import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import java.util.zip.ZipFile
import java.security.MessageDigest
import java.io.DataInputStream
import java.net.URLClassLoader
import java.lang.invoke.MethodType
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
    id("org.jetbrains.intellij.platform") version "2.7.1"
}

val localIdePath = providers.gradleProperty("breedLabLocalIdePath").orNull

kotlin { jvmToolchain(21) }

repositories {
    mavenCentral()
    google {
        content {
            includeGroupByRegex("androidx\\..*")
            onlyForConfigurations("replayShowcaseRuntime")
        }
    }
    maven("https://www.jetbrains.com/intellij-repository/releases") {
        content { includeGroup("com.jetbrains.intellij.platform") }
    }
    intellijPlatform { defaultRepositories() }
}

val toolkitVersion = "0.8.0"

dependencies {
    implementation(project(":core"))
    implementation(project(":runner"))
    implementation("org.evoleq.toolkit:toolkit-evolution:$toolkitVersion")
    testImplementation(kotlin("test"))
    implementation("org.evoleq.toolkit:toolkit-graph:$toolkitVersion")
    implementation("org.evoleq.toolkit:toolkit-graph-json:$toolkitVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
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

// Standalone runtime deliberately does not inherit plugin/IDE runtime dependencies.
val replayJewelVersion = "0.42.0-263.7307.353"
val replayComposeVersion = "1.12.1"
val replayCoroutinesVersion = "1.11.0-intellij-1"
val replayKotlinVersion = "2.4.21-RC"
val replayIcons = setOf("icons-api", "icons-impl", "icons-api-rendering")
val replayShowcaseRuntime by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    // Icons require the fork ABI. Replace both standard core entry points, never the fork.
    // This policy belongs only to the standalone graph, not plugin or test runtimes.
    resolutionStrategy.dependencySubstitution {
        listOf("kotlinx-coroutines-core", "kotlinx-coroutines-core-jvm").forEach { core ->
            substitute(module("org.jetbrains.kotlinx:$core"))
                .using(module("org.jetbrains.intellij.deps.kotlinx:kotlinx-coroutines-core-jvm:$replayCoroutinesVersion"))
                .because("Published icons require IntelliJ coroutine ABI; one JVM core provider")
        }
    }
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
    }
}

dependencies {
    constraints {
        add(replayShowcaseRuntime.name, "org.jetbrains.kotlin:kotlin-stdlib:$replayKotlinVersion") {
            version { strictly(replayKotlinVersion) }
            because("Preserve the published icons runtime requirement; do not downgrade its ABI")
        }
    }
    // Existing tests still compile against IDE-bundled UI; only the new theme is added.
    testCompileOnly("org.jetbrains.jewel:jewel-int-ui-standalone:$replayJewelVersion") {
        isTransitive = false
    }
    add(replayShowcaseRuntime.name, project(":core"))
    add(replayShowcaseRuntime.name, project(":runner"))
    add(replayShowcaseRuntime.name, "org.evoleq.toolkit:toolkit-evolution:$toolkitVersion")
    add(replayShowcaseRuntime.name, "org.evoleq.toolkit:toolkit-graph:$toolkitVersion")
    add(replayShowcaseRuntime.name, "org.jetbrains.jewel:jewel-int-ui-standalone:$replayJewelVersion")
    // This Linux x64 host: published desktop runtime selects its matching Skiko native artifact.
    add(replayShowcaseRuntime.name, "org.jetbrains.compose.desktop:desktop-jvm-linux-x64:$replayComposeVersion") {
        exclude(group = "org.jetbrains.compose.material")
    }
}

val replayShowcaseClasspath = files(sourceSets.main.get().output, sourceSets.test.get().output,
    replayShowcaseRuntime)

// Read actual method references, including fork-specific names, without executing icon code.
data class ReplayMethodRef(val owner: String, val name: String, val descriptor: String)
fun replayCoroutineReferences(bytes: ByteArray): Set<ReplayMethodRef> {
    DataInputStream(bytes.inputStream()).use { input ->
        check(input.readInt() == 0xCAFEBABE.toInt()) { "Invalid class file" }
        input.readUnsignedShort() // minor
        input.readUnsignedShort() // major
        val pool = arrayOfNulls<Any>(input.readUnsignedShort())
        var index = 1
        while (index < pool.size) {
            when (val tag = input.readUnsignedByte()) {
                1 -> pool[index] = input.readUTF()
                7, 8, 16, 19, 20 -> pool[index] = input.readUnsignedShort()
                9, 10, 11, 12, 17, 18 -> pool[index] =
                    intArrayOf(tag, input.readUnsignedShort(), input.readUnsignedShort())
                3, 4 -> input.readInt()
                5, 6 -> { input.readLong(); index++ }
                15 -> { input.readUnsignedByte(); input.readUnsignedShort() }
                else -> error("Unknown constant pool tag $tag")
            }
            index++
        }
        return pool.filterIsInstance<IntArray>().filter { it[0] == 10 || it[0] == 11 }
            .map { ref ->
                val owner = pool[pool[ref[1]] as Int] as String
                val signature = pool[ref[2]] as IntArray
                ReplayMethodRef(owner, pool[signature[1]] as String, pool[signature[2]] as String)
            }.filter { it.owner.startsWith("kotlinx/coroutines/") }.toSet()
    }
}

// Executable artifact contract. A partial graph is diagnostic evidence, never success.
val reportReplayShowcaseClasspath by tasks.registering {
    // Retain project artifact production without resolving external dependencies before doLast.
    dependsOn(":core:jar", ":runner:jar")
    val report = layout.buildDirectory.file("reports/replay-showcase-classpath.txt")
    outputs.file(report)
    outputs.upToDateWhen { false }
    doLast {
        // Do not dependOn the configuration: resolution must reach this diagnostic writer.
        val view = replayShowcaseRuntime.incoming.artifactView { isLenient = true }.artifacts
        val artifacts = view.artifacts.sortedBy { it.id.componentIdentifier.displayName }
        val unresolved = replayShowcaseRuntime.incoming.resolutionResult.allDependencies
            .filterIsInstance<UnresolvedDependencyResult>()
        // Gradle's exception message formatter itself failed in the baseline. Avoid getMessage.
        val failures = unresolved.map { "UNRESOLVED ${it.requested.displayName} [${it.failure.javaClass.name}]" } +
            view.failures.map { "ARTIFACT_FAILURE [${it.javaClass.name}]" } +
            artifacts.filterNot { it.file.isFile }.map { "MISSING_ARTIFACT ${it.id.componentIdentifier.displayName}" }
        val runtimeFiles = files(sourceSets.main.get().output, sourceSets.test.get().output,
            artifacts.map { it.file }).files
        val rows = artifacts.map { artifact ->
            val hash = if (artifact.file.isFile) MessageDigest.getInstance("SHA-256").digest(artifact.file.readBytes())
                .joinToString("") { "%02x".format(it) } else "MISSING"
            "${artifact.id.componentIdentifier.displayName} sha256=$hash ${artifact.file.absolutePath}"
        }
        val runtimeCoordinates = artifacts.mapNotNull { it.id.componentIdentifier as? ModuleComponentIdentifier }
        val text = "STATUS=UNVALIDATED\nJBR=${intellijPlatform.platformPath.resolve("jbr/bin/java")}\n" +
            failures.joinToString("\n") + "\nARTIFACTS\n" + rows.joinToString("\n") +
            "\nKOTLIN/COROUTINES SELECTED\n" + runtimeCoordinates.filter {
                it.group == "org.jetbrains.kotlin" || it.module.startsWith("kotlinx-coroutines")
            }.joinToString("\n") { it.displayName } + "\nCLASSPATH\n" +
            runtimeFiles.joinToString("\n") { it.absolutePath } + "\n"
        val reportFile = report.get().asFile.apply { parentFile.mkdirs(); writeText(text) }
        println("Replay Showcase provenance (validation pending): $reportFile")
        check(failures.isEmpty()) { "Incomplete standalone graph; see $reportFile" }
        val owners = mutableMapOf<String, MutableList<String>>()
        val coroutineRefs = mutableSetOf<ReplayMethodRef>()
        runtimeFiles.filter { it.extension == "jar" }.forEach { jar ->
            val isIcons = artifacts.any { artifact ->
                val id = artifact.id.componentIdentifier as? ModuleComponentIdentifier
                artifact.file == jar && id?.group == "com.jetbrains.intellij.platform" && id.module in replayIcons
            }
            ZipFile(jar).use { zip ->
                zip.entries().asSequence().filter { it.name.endsWith(".class") }.forEach { entry ->
                    if (listOf("org/jetbrains/jewel/", "androidx/compose/", "org/jetbrains/skiko/",
                            "kotlinx/coroutines/", "kotlin/").any { entry.name.startsWith(it) }) {
                        owners.getOrPut(entry.name) { mutableListOf() }.add(jar.name)
                    }
                    if (isIcons) coroutineRefs += replayCoroutineReferences(zip.getInputStream(entry).use { it.readBytes() })
                }
                check(zip.getEntry("com/intellij/openapi/application/ApplicationManager.class") == null) {
                    "IDE application classes leaked into standalone runtime: $jar"
                }
            }
        }
        val duplicates = owners.filterValues { it.size > 1 }
        check(duplicates.isEmpty()) { "Duplicate standalone classes: $duplicates" }
        check(owners.containsKey("org/jetbrains/jewel/intui/standalone/theme/IntUiThemeKt.class")) {
            "Resolved standalone theme package differs; inspect exact artifact before launch"
        }
        val cores = runtimeCoordinates.filter { it.module in setOf("kotlinx-coroutines-core", "kotlinx-coroutines-core-jvm") }
        check(cores.size == 1 && cores.single().group == "org.jetbrains.intellij.deps.kotlinx" &&
            cores.single().version == replayCoroutinesVersion) { "Expected one IntelliJ JVM core provider: $cores" }
        check(runtimeCoordinates.any { it.group == "org.jetbrains.kotlin" && it.module == "kotlin-stdlib" &&
            it.version == replayKotlinVersion }) { "Kotlin runtime alignment drift" }
        val platformModules = runtimeCoordinates.filter { it.group == "com.jetbrains.intellij.platform" }
        check(platformModules.map { it.module }.toSet() == replayIcons &&
            platformModules.all { it.version == "263.7307.353" }) {
            "Unexpected IntelliJ platform dependency in standalone runtime"
        }
        check(coroutineRefs.isNotEmpty()) { "No icons coroutine references inspected; binary proof missing" }
        // The isolated loader has no Gradle/plugin classes and never initializes target classes.
        URLClassLoader(runtimeFiles.map { it.toURI().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader()).use { loader ->
            fun methods(type: Class<*>): List<java.lang.reflect.Method> =
                type.declaredMethods.toList() + type.interfaces.flatMap { methods(it) } +
                    (type.superclass?.let { methods(it) } ?: emptyList())
            coroutineRefs.sortedBy { it.toString() }.forEach { ref ->
                reportFile.appendText("COROUTINE_ABI_CHECK $ref\n")
                val owner = Class.forName(ref.owner.replace('/', '.'), false, loader)
                val found = if (ref.name == "<init>") owner.declaredConstructors.any {
                    MethodType.methodType(Void.TYPE, it.parameterTypes.toList()).toMethodDescriptorString() == ref.descriptor
                } else methods(owner).any {
                    it.name == ref.name && MethodType.methodType(it.returnType, it.parameterTypes.toList())
                        .toMethodDescriptorString() == ref.descriptor
                }
                check(found) { "Missing icons coroutine binary contract: $ref; see $reportFile" }
            }
        }
        val skikoVersions = runtimeCoordinates.filter { it.group == "org.jetbrains.skiko" }.map { it.version }.toSet()
        check(skikoVersions.size == 1) { "Expected one Skiko version: $skikoVersions" }
        check(runtimeCoordinates.any { it.module == "skiko-awt-runtime-linux-x64" }) { "Missing Linux x64 Skiko native runtime" }
        check(runtimeCoordinates.filter { it.group == "org.jetbrains.jewel" }
            .all { it.version == replayJewelVersion }) { "Jewel version drift" }
        reportFile.appendText("STATUS=VALIDATED\n")
    }
}

tasks.register<JavaExec>("runReplayShowcase") {
    dependsOn(tasks.testClasses, reportReplayShowcaseClasspath)
    executable = intellijPlatform.platformPath.resolve("jbr/bin/java").toString()
    classpath = replayShowcaseClasspath
    mainClass = "org.evoleq.breed.lab.ui.ReplayShowcaseKt"
    // No bundled native path: Skiko loads the native artifact from this isolated runtime.
}

// Same isolated standalone Jewel graph as Replay; fixtures and entry remain test-only.
tasks.register<JavaExec>("runMissionGraphShowcase") {
    dependsOn(tasks.testClasses, reportReplayShowcaseClasspath)
    classpath = replayShowcaseClasspath
    mainClass = "org.evoleq.breed.lab.ui.MissionGraphShowcaseKt"
}

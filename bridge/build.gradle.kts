plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

val stageBridgeRuntime by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("runtime"))
    from(tasks.jar)
    from(configurations.runtimeClasspath)
}

val smokeDir = layout.buildDirectory.dir("ping-smoke")
val stagePingSmoke by tasks.registering(Sync::class) {
    into(smokeDir)
    from(tasks.jar)
    from(configurations.testRuntimeClasspath)
    from(sourceSets["test"].output) { into("test") }
}

val pingClasspath = files(smokeDir.map { it.dir("test") }, fileTree(smokeDir) { include("*.jar") })
val bridgeTest by tasks.registering(JavaExec::class) {
    dependsOn(stagePingSmoke)
    classpath = pingClasspath
    mainClass.set("org.evoleq.breed.bridge.PingTestKt")
}

val desktopPingTest by tasks.registering(JavaExec::class) {
    dependsOn(stagePingSmoke)
    classpath = pingClasspath
    mainClass.set("org.evoleq.breed.bridge.DesktopInterop")
    workingDir = projectDir
}

tasks.check {
    dependsOn(bridgeTest)
    // The JDK-only suite remains usable on hosts without the optional desktop runtime.
    val paths = providers.environmentVariable("PATH").orNull.orEmpty().split(File.pathSeparator)
    if (paths.any { File(it, "node").canExecute() || File(it, "node.exe").canExecute() })
        dependsOn(desktopPingTest)
}

plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

val smokeDir = layout.buildDirectory.dir("ping-smoke")
val stagePingSmoke by tasks.registering(Sync::class) {
    into(smokeDir)
    from(tasks.jar)
    from(configurations.testRuntimeClasspath)
    from(sourceSets["test"].output) { into("test") }
}

val bridgeTest by tasks.registering(JavaExec::class) {
    dependsOn(stagePingSmoke)
    classpath = files(smokeDir.map { it.dir("test") }, fileTree(smokeDir) { include("*.jar") })
    mainClass.set("org.evoleq.breed.bridge.PingTestKt")
}
tasks.check { dependsOn(bridgeTest) }

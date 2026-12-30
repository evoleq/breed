plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(21) }

dependencies { implementation(project(":codex")); implementation(project(":claude")); implementation(project(":copilot")) }
dependencies { implementation(project(":archive-runner")) }
application { mainClass.set("org.evoleq.breed.pilot.MainKt") }

val pilotTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.pilot.PilotTestKt")
}
tasks.check { dependsOn(pilotTest) }

val authorityTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.pilot.AuthorityTestKt")
}
tasks.check { dependsOn(authorityTest) }

val roleLimitTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.pilot.RoleLimitTestKt")
}
tasks.check { dependsOn(roleLimitTest) }

val authorityTestJar by tasks.registering(Jar::class) {
    archiveClassifier.set("authority-test")
    from(sourceSets["test"].output) { include("org/evoleq/breed/pilot/AuthorityTestKt*.class") }
}

tasks.register<Zip>("authorityTestZip") {
    description = "Package the isolated signed-decision test with its JVM dependencies"
    archiveFileName.set("breed-authority-test.zip")
    into("breed-authority-test") {
        from(rootProject.file("LICENSE"))
        from("src/authority-test/README.md")
        into("lib") {
            from(authorityTestJar, tasks.jar, configurations.runtimeClasspath)
        }
    }
}
// In-process helper contracts only; deliberately never invokes pilot() or a role/provider.
val continuousPilotTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.pilot.ContinuousPilotTestKt")
}
val managedPilotConfigurationTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.pilot.ManagedPilotConfigurationTestKt")
    maxHeapSize = "256m"
}

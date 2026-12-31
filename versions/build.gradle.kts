plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(21) }
application { mainClass.set("org.evoleq.breed.versions.MainKt") }
tasks.startScripts { enabled = false }
val versionsTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.versions.ReleaseTestKt")
}
tasks.check { dependsOn(versionsTest) }
val managedReleaseTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.versions.ManagedReleaseTestKt")
    maxHeapSize = "256m"
}
val packagingTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.versions.PackagingTestKt")
    maxHeapSize = "256m"
    args(rootProject.projectDir.absolutePath)
}
// Explicit code-artifact build/inspection; never installs into an operational root or starts a launcher.
val distributionTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses, ":pilot:installDist", ":archive-cli:installDist", ":versions:installDist")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.versions.DistributionTestKt")
    maxHeapSize = "256m"
    doFirst { args(rootProject.projectDir.absolutePath, providers.gradleProperty("breedSourceCommit").get()) }
}

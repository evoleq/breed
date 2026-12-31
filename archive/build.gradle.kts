plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

val archiveTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.InventoryTestKt")
}
tasks.check { dependsOn(archiveTest) }
val rescueTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.RescueTestKt")
}
// Explicit opt-in local adapter test, not attached to check or a full application/E2E run.
val rescueAgeTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.RescueAgeTestKt")
    doFirst { args(providers.gradleProperty("breedAgeTestDirectory").get()) }
}
tasks.check { dependsOn(rescueTest) }
val deliveryTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.DeliveryTestKt")
}
val restoreTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.RestoreTestKt")
}
tasks.check { dependsOn(deliveryTest, restoreTest) }
val continuousTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.ContinuousTestKt")
}
tasks.check { dependsOn(continuousTest) }

dependencies { api(project(":versions")) }

// Focused invented managed-storage contracts. No CLI, provider, cipher process or delivery task.
dependencies { testImplementation(project(":archive-runner")) }
val managedArchiveTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.ManagedArchiveTestKt")
    maxHeapSize = "256m"
}
// P4 invented in-process contracts only; no launcher, subprocess, provider or delivery.
val managedTransitionTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.ManagedTransitionTestKt")
    maxHeapSize = "256m"
}
// P5 optional metadata/rollback contracts; all source bytes invented, fake ciphers only.
val provenanceTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.ProvenanceTestKt")
    maxHeapSize = "256m"
}

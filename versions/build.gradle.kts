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

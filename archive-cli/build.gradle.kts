plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(21) }
dependencies { implementation(project(":archive")) }
application { mainClass.set("org.evoleq.breed.archive.cli.MainKt") }
// Only the quiet launchers in src/dist/bin may launch real inventories.
tasks.startScripts { enabled = false }
val archiveCliTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.cli.InventoryCliTestKt")
}
tasks.check { dependsOn(archiveCliTest) }

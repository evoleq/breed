plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

val archiveTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.InventoryTestKt")
}
tasks.check { dependsOn(archiveTest) }

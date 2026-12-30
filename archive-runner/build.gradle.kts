plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }
dependencies { api(project(":archive")); api(project(":runner")) }
val archiveRunnerTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.archive.runner.ArchiveRunnerTestKt")
    doFirst {
        systemProperty("breed.continuous.testRoot", providers.gradleProperty("breedContinuousTestRoot")
            .getOrElse(layout.buildDirectory.dir("synthetic-continuous").get().asFile.absolutePath))
    }
}
tasks.check { dependsOn(archiveRunnerTest) }

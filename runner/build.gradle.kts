plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }
dependencies { api(project(":core")); api(project(":workflow")); api(project(":versions")) }
val runnerTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.runner.RunnerTestKt")
}
tasks.check { dependsOn(runnerTest) }

plugins { kotlin("jvm") }
kotlin { jvmToolchain(21) }
dependencies { implementation(project(":core")) }
val cooperationTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.workflow.CooperationTestKt")
}
tasks.check { dependsOn(cooperationTest) }

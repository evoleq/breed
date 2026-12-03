plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(21) }

dependencies { implementation(project(":codex")) }
application { mainClass.set("org.evoleq.breed.pilot.MainKt") }

val pilotTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.pilot.PilotTestKt")
}
tasks.check { dependsOn(pilotTest) }

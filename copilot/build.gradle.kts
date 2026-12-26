plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

dependencies {
    api(project(":runner"))
    implementation(project(":reply"))
}

val copilotTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.copilot.CopilotTestKt")
}
tasks.check { dependsOn(copilotTest) }

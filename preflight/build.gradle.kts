plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":runner"))
    implementation(project(":codex"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

application { mainClass.set("org.evoleq.breed.preflight.MainKt") }

val preflightTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.preflight.PreflightTestKt")
}
tasks.check { dependsOn(preflightTest) }

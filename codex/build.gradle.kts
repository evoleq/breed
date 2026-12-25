plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

dependencies {
    api(project(":runner"))
    implementation(project(":reply"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

val codexTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.codex.CodexTestKt")
}
tasks.check { dependsOn(codexTest) }

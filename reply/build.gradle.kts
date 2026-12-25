plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

dependencies {
    api(project(":core"))
    api(project(":workflow"))
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

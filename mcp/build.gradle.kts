plugins {
    kotlin("jvm")
    application
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":pilot"))
    implementation(project(":runner"))
    implementation("io.modelcontextprotocol:kotlin-sdk-server:0.16.0")
    implementation("io.ktor:ktor-server-cio:3.5.2")
}

application { mainClass.set("org.evoleq.breed.mcp.MainKt") }

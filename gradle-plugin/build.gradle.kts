plugins {
    id("com.gradle.plugin-publish") version "2.2.1"
}
group = "org.evoleq.breed"
version = "0.1.0-alpha.1"

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

gradlePlugin {
    website = "https://github.com/evoleq/breed"
    vcsUrl = "https://github.com/evoleq/breed.git"
    plugins {
        create("beesAndDrones") {
            id = "org.evoleq.bees.n.drones"
            implementationClass = "org.evoleq.breed.gradle.BreedPlugin"
            displayName = "Bees ’n’ Drones"
            description = "Configure a Breed mission from a Gradle project."
            tags = listOf("breed", "mcp", "workflow")
        }
    }
}

publishing {
    repositories {
        maven {
            name = "experiment"
            url = layout.buildDirectory.dir("experiment-repository").get().asFile.toURI()
        }
        maven {
            name = "gitHubPackages"
            url = uri("https://maven.pkg.github.com/evoleq/breed")
            credentials {
                username = providers.environmentVariable("GITHUB_ACTOR").orNull
                password = providers.environmentVariable("GITHUB_TOKEN").orNull
            }
        }
    }
}

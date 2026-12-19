plugins {
    id("com.gradle.plugin-publish") version "2.2.1"
}
group = "org.evoleq.breed"
version = "0.1.0-alpha.3"

// Keep Central metadata and supplementary jars out of existing release paths.
if (providers.gradleProperty("centralStaging").isPresent) {
    java {
        withSourcesJar()
        withJavadocJar()
    }
    publishing {
        repositories.maven {
            name = "centralStaging"
            url = layout.buildDirectory.dir("central-staging").get().asFile.toURI()
        }
        // java-gradle-plugin also creates the marker publication, after evaluation.
        publications.withType<MavenPublication>().configureEach {
            pom {
                name.set("Bees ’n’ Drones")
                description.set("Configure a Breed mission from a Gradle project.")
                url.set("https://github.com/evoleq/breed")
                licenses {
                    license {
                        name.set("Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        id.set("evoleq")
                        name.set("Breed contributors")
                        url.set("https://github.com/evoleq/breed/graphs/contributors")
                    }
                }
                scm {
                    connection.set("scm:git:https://github.com/evoleq/breed.git")
                    developerConnection.set("scm:git:ssh://git@github.com/evoleq/breed.git")
                    url.set("https://github.com/evoleq/breed")
                }
            }
        }
    }
}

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

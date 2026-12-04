# Bees ’n’ Drones in IntelliJ

This alpha exposes the Gradle configuration task for the Breed MCP pilot.
The Gradle plugin and the running Breed service are separate components.

Add the repository inside the consuming build's existing
`pluginManagement.repositories` in `settings.gradle.kts`:

```kotlin
maven("https://maven.pkg.github.com/evoleq/breed") {
    content {
        includeGroup("org.evoleq.bees.n.drones")
        includeGroup("org.evoleq.breed")
    }
    credentials {
        username = providers.gradleProperty("breedPackagesUser").orNull
        password = providers.gradleProperty("breedPackagesToken").orNull
    }
}
```

Set `breedPackagesUser` and `breedPackagesToken` in your user Gradle
properties, outside the project. GitHub Packages requires a classic token with
`read:packages` and access to the package and repository. Use your actual
Gradle user home if IntelliJ is configured to override it.

Add the plugin and mission configuration to the root `build.gradle.kts`:

```kotlin
plugins {
    id("org.evoleq.bees.n.drones") version "0.1.0-alpha.1"
}

breed {
    projectId.set("solawi-bid")
    missionId.set("solawi-bid-alpha-01")
    verificationContractId.set("solawi-bid-alpha-v1")
}
```

Reload the Gradle project in IntelliJ and run `breed > writeBreedPilotConfig`
in the Gradle tool window. If the task tree is disabled, use **Execute Gradle
Task** from the same window and enter `writeBreedPilotConfig`. The output is
`build/breed/pilot.properties`. This task generates configuration without
starting a mission or invoking an agent.

# Bees ’n’ Drones in IntelliJ

This alpha exposes the Gradle configuration task for the Breed MCP pilot.
The Gradle plugin and the running Breed service are separate components.

Version [`0.1.0-alpha.3`](https://plugins.gradle.org/plugin/org.evoleq.bees.n.drones/0.1.0-alpha.3)
is available from the Gradle Plugin Portal and Maven Central. With Gradle's
default plugin repositories, use the `plugins` block below directly.
If you maintain a custom `pluginManagement.repositories` block, include
`gradlePluginPortal()` there for Portal resolution.

To select Maven Central exclusively for Breed, use this filter inside
`pluginManagement.repositories` in `settings.gradle.kts`. It takes
precedence over the other plugin repositories for both Breed groups.

```kotlin
exclusiveContent {
    forRepository { mavenCentral() }
    filter {
        includeGroup("org.evoleq.bees.n.drones")
        includeGroup("org.evoleq.breed")
    }
}
```

Remove the old Breed GitHub Packages repository block if present.
The public download needs no GitHub credentials. A `mavenCentral()` entry
solely in the project's dependency repositories does not configure plugin
resolution.

Add the plugin and mission configuration to the root `build.gradle.kts`:

```kotlin
plugins {
    id("org.evoleq.bees.n.drones") version "0.1.0-alpha.3"
}

breed {
    projectId.set("solawi-bid")
    missionId.set("solawi-bid-alpha-01")
    verificationContractId.set("solawi-bid-alpha-v1")
}
```

To verify plugin resolution without writing a pilot configuration, run
`./gradlew help --task writeBreedPilotConfig`. To test the standalone Breed
example, use `gradle -p examples/bees-n-drones -PbreedPortal help --task writeBreedPilotConfig`
or substitute `-PbreedCentral` for Maven Central. See the
[Portal release](experiments/bees-n-drones-portal-alpha-3.md) and
[Central release](experiments/sma-475-maven-central-resolution-test.md) reports.

Reload the Gradle project in IntelliJ and run `breed > writeBreedPilotConfig`
in the Gradle tool window. If the task tree is disabled, use **Execute Gradle
Task** from the same window and enter `writeBreedPilotConfig`. The output is
`build/breed/pilot.properties`. This task generates configuration without
starting a mission or invoking an agent.

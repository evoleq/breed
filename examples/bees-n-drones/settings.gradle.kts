pluginManagement {
    repositories {
        when {
            providers.gradleProperty("breedPortal").isPresent -> gradlePluginPortal()
            providers.gradleProperty("breedCentral").isPresent -> mavenCentral()
            providers.gradleProperty("breedCentralStaging").isPresent ->
                maven("../../gradle-plugin/build/central-staging")
            providers.gradleProperty("breedLocalRepository").isPresent ->
                maven("../../gradle-plugin/build/experiment-repository")
            else -> maven("https://maven.pkg.github.com/evoleq/breed") {
                credentials {
                    username = providers.environmentVariable("GITHUB_ACTOR").orNull
                    password = providers.environmentVariable("GITHUB_TOKEN").orNull
                }
            }
        }
    }
}
rootProject.name = "breed-gradle-plugin-example"

pluginManagement {
    repositories {
        maven {
            val useLocal = providers.gradleProperty("breedLocalRepository").isPresent
            when {
                providers.gradleProperty("breedCentral").isPresent ->
                    url = uri("https://repo.maven.apache.org/maven2/")
                providers.gradleProperty("breedCentralStaging").isPresent ->
                    url = uri("../../gradle-plugin/build/central-staging")
                useLocal -> url = uri("../../gradle-plugin/build/experiment-repository")
                else -> {
                    url = uri("https://maven.pkg.github.com/evoleq/breed")
                    credentials {
                        username = providers.environmentVariable("GITHUB_ACTOR").orNull
                        password = providers.environmentVariable("GITHUB_TOKEN").orNull
                    }
                }
            }
        }
    }
}
rootProject.name = "breed-gradle-plugin-example"

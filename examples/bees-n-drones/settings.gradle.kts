pluginManagement {
    repositories {
        maven {
            val useLocal = providers.gradleProperty("breedLocalRepository").isPresent
            url = if (useLocal) uri("../../gradle-plugin/build/experiment-repository")
                  else uri("https://maven.pkg.github.com/evoleq/breed")
            if (!useLocal) {
                credentials {
                    username = providers.environmentVariable("GITHUB_ACTOR").orNull
                    password = providers.environmentVariable("GITHUB_TOKEN").orNull
                }
            }
        }
    }
}
rootProject.name = "breed-gradle-plugin-example"

plugins { kotlin("jvm"); `java-library` }
kotlin { jvmToolchain(21) }

val bridgeTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.evoleq.breed.bridge.PingTestKt")
}
tasks.check { dependsOn(bridgeTest) }

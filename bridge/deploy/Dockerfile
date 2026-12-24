# Build from the repository root. The build context is allowlisted next to this file.
FROM gradle:8.14.9-jdk21 AS build
USER gradle
WORKDIR /home/gradle
COPY --chown=gradle:gradle build.gradle.kts ./
COPY --chown=gradle:gradle bridge/build.gradle.kts ./bridge/
COPY --chown=gradle:gradle bridge/src/main ./bridge/src/main
RUN printf '%s\n' 'rootProject.name = "breed"' 'include(":bridge")' > settings.gradle.kts \
    && gradle --no-daemon --max-workers=2 :bridge:stageBridgeRuntime

FROM eclipse-temurin:21.0.13.1_2-jre-noble
COPY --from=build /home/gradle/bridge/build/runtime/*.jar /opt/bridge/
USER 65532:65532
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-Djdk.httpserver.maxConnections=16", "-Dsun.net.httpserver.maxReqHeaders=24", "-Dsun.net.httpserver.maxReqHeaderSize=8192", "-Dsun.net.httpserver.maxReqTime=5000", "-Dsun.net.httpserver.maxRspTime=10000", "-cp", "/opt/bridge/*", "org.evoleq.breed.bridge.BridgeService"]

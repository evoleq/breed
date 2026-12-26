# Build from the repository root. The build context is allowlisted next to this file.
FROM gradle:8.14.9-jdk21@sha256:443da3d1fae2b4da2f4ca1e2de1d232bed1efa8180a4d6788a32ce966d38f4b9 AS build
USER gradle
WORKDIR /home/gradle
COPY --chown=gradle:gradle build.gradle.kts ./
COPY --chown=gradle:gradle bridge/build.gradle.kts ./bridge/
COPY --chown=gradle:gradle bridge/src/main ./bridge/src/main
RUN printf '%s\n' 'rootProject.name = "breed"' 'include(":bridge")' > settings.gradle.kts \
    && gradle --no-daemon --max-workers=2 :bridge:stageBridgeRuntime \
    && mkdir data && mkdir -m 0700 data/bridge-handover

FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:24993b031606539deb2743c4623a63285995177fcabbf8f99378a241dddab5f7
COPY --from=build /home/gradle/bridge/build/runtime/*.jar /opt/bridge/
# A new volume inherits this owner. Only the handover server uses it.
COPY --from=build --chown=65532:65532 /home/gradle/data/ /var/lib/
USER 65532:65532
# Request and response limits are in seconds in this JDK, although its documentation says milliseconds.
# The container trial checks the effect. Repeat it after every Java update.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-Djdk.httpserver.maxConnections=16", "-Dsun.net.httpserver.maxReqHeaders=24", "-Dsun.net.httpserver.maxReqHeaderSize=8192", "-Dsun.net.httpserver.maxReqTime=5", "-Dsun.net.httpserver.maxRspTime=10", "-cp", "/opt/bridge/*", "org.evoleq.breed.bridge.BridgeService"]

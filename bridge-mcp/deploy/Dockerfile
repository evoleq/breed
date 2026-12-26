FROM gradle:8.14.9-jdk21@sha256:443da3d1fae2b4da2f4ca1e2de1d232bed1efa8180a4d6788a32ce966d38f4b9 AS build
USER gradle
WORKDIR /home/gradle
COPY --chown=gradle:gradle build.gradle.kts ./build.gradle.kts
COPY --chown=gradle:gradle settings.gradle.kts ./settings.gradle.kts
COPY --chown=gradle:gradle bridge-mcp ./bridge-mcp
RUN gradle --no-daemon --max-workers=2 :bridge-mcp:installDist

FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:24993b031606539deb2743c4623a63285995177fcabbf8f99378a241dddab5f7
COPY --from=build /home/gradle/bridge-mcp/build/install/bridge-mcp /opt/bridge-mcp/
USER 65532:65532
ENTRYPOINT ["/opt/bridge-mcp/bin/bridge-mcp"]

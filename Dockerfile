FROM gradle:8.14.3-jdk21 AS build
WORKDIR /source
COPY build.gradle.kts settings.gradle.kts ./
COPY core core
COPY workflow workflow
COPY runner runner
COPY codex codex
COPY pilot pilot
COPY mcp mcp
RUN gradle --no-daemon :mcp:installDist

FROM eclipse-temurin:21-jre
LABEL org.opencontainers.image.source="https://github.com/evoleq/breed"
RUN groupadd --gid 10001 breed \
    && useradd --uid 10001 --gid breed breed \
    && install -d -m 0700 -o breed -g breed /var/lib/breed/state
COPY --from=build /source/mcp/build/install/mcp /opt/breed
USER 10001:10001
ENV BREED_MCP_BIND=0.0.0.0
EXPOSE 8740
ENTRYPOINT ["/opt/breed/bin/mcp"]
CMD ["/config/pilot.properties"]

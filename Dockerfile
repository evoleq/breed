FROM gradle:8.14.3-jdk21 AS build
WORKDIR /source
COPY build.gradle.kts settings.gradle.kts ./
COPY core core
COPY workflow workflow
COPY runner runner
COPY codex codex
COPY pilot pilot
COPY mcp mcp
COPY preflight/build.gradle.kts preflight/build.gradle.kts
RUN gradle --no-daemon :mcp:installDist :pilot:installDist

FROM eclipse-temurin:21-jre AS runtime
LABEL org.opencontainers.image.source="https://github.com/evoleq/breed"
RUN groupadd --gid 10001 breed \
    && useradd --uid 10001 --gid breed breed \
    && install -d -m 0700 -o breed -g breed /var/lib/breed/state

FROM runtime AS pilot
RUN apt-get update \
    && apt-get install -y --no-install-recommends bubblewrap ca-certificates git \
    && rm -rf /var/lib/apt/lists/* \
    && install -d -m 0700 -o breed -g breed /home/breed /var/lib/breed-work /var/lib/breed-codex
COPY --from=build /source/pilot/build/install/pilot /opt/breed-pilot
USER 10001:10001
ENV HOME=/home/breed CODEX_HOME=/var/lib/breed-codex
WORKDIR /var/lib/breed-work
ENTRYPOINT ["/opt/breed-pilot/bin/pilot"]
CMD ["/config/pilot.properties", "status"]

FROM runtime AS mcp
COPY --from=build /source/mcp/build/install/mcp /opt/breed
USER 10001:10001
ENV BREED_MCP_BIND=0.0.0.0
EXPOSE 8740
ENTRYPOINT ["/opt/breed/bin/mcp"]
CMD ["/config/pilot.properties"]

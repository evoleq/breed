FROM gradle:8.14.3-jdk21 AS build
WORKDIR /source
COPY build.gradle.kts settings.gradle.kts ./
COPY core core
COPY workflow workflow
COPY runner runner
COPY archive archive
COPY archive-runner archive-runner
COPY versions versions
COPY reply reply
COPY codex codex
COPY claude claude
COPY copilot copilot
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

FROM pilot AS pilot-claude
ARG CLAUDE_VERSION=2.1.358
ARG CLAUDE_SHA256_AMD64=b4867406bbf4053e627d466a46dde08b509962e4f0cd240deefc08ed440617d5
ARG CLAUDE_SHA256_ARM64=8e28298e689f84b8fbe66f09ecf9acade601a50383a2bf4631bb33dd1c21c401
USER root
RUN case "$(dpkg --print-architecture)" in \
        amd64) platform=linux-x64; checksum=$CLAUDE_SHA256_AMD64 ;; \
        arm64) platform=linux-arm64; checksum=$CLAUDE_SHA256_ARM64 ;; \
        *) echo "Unsupported architecture" >&2; exit 1 ;; \
    esac \
    && apt-get update \
    && apt-get install -y --no-install-recommends curl socat \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL -o /usr/local/bin/claude \
        "https://downloads.claude.ai/claude-code-releases/$CLAUDE_VERSION/$platform/claude" \
    && echo "$checksum  /usr/local/bin/claude" | sha256sum --check \
    && chmod 755 /usr/local/bin/claude \
    && install -d -m 0700 -o breed -g breed /var/lib/breed-claude
USER 10001:10001
ENV CLAUDE_CONFIG_DIR=/var/lib/breed-claude

FROM pilot-claude AS pilot-copilot
ARG COPILOT_VERSION=1.0.129
ARG COPILOT_SHA256_AMD64=b505a3226876543e5f24a20fe00916b80ece8d349a78e7ab6d37dcb368bddf87
ARG COPILOT_SHA256_ARM64=cf54443fc1a324fa72eb1a5a94f22f622252b54bf43af7c9d8e892f155ea6701
USER root
RUN case "$(dpkg --print-architecture)" in \
        amd64) platform=linux-x64; checksum=$COPILOT_SHA256_AMD64 ;; \
        arm64) platform=linux-arm64; checksum=$COPILOT_SHA256_ARM64 ;; \
        *) echo "Unsupported architecture" >&2; exit 1 ;; \
    esac \
    && curl -fsSL -o /tmp/copilot.tar.gz \
        "https://github.com/github/copilot-cli/releases/download/v$COPILOT_VERSION/copilot-$platform.tar.gz" \
    && echo "$checksum  /tmp/copilot.tar.gz" | sha256sum --check \
    && tar -xzf /tmp/copilot.tar.gz -C /usr/local/bin \
    && rm /tmp/copilot.tar.gz \
    && install -d -m 755 /opt/breed-copilot-cache \
    && HOME=/tmp COPILOT_HOME=/tmp XDG_CACHE_HOME=/opt/breed-copilot-cache copilot --help >/dev/null \
    && chmod -R a-w /opt/breed-copilot-cache
USER 10001:10001

FROM runtime AS mcp
COPY --from=build /source/mcp/build/install/mcp /opt/breed
USER 10001:10001
ENV BREED_MCP_BIND=0.0.0.0
EXPOSE 8740
ENTRYPOINT ["/opt/breed/bin/mcp"]
CMD ["/config/pilot.properties"]

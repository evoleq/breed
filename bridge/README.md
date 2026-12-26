# Breed Bridge · local ping experiment

**Draft for isolated testing.** [BridgeService](src/main/kotlin/org/evoleq/breed/bridge/BridgeService.kt)
has two explicit modes. The gateway accepts an internal HTTP ping and a separate
mutually authenticated responder connection. The client only dials out.
The [desktop MCP adapter](desktop/README.md) keeps its separate stdio and
raw TLS caller transport. The HTTP listener cannot accept a desktop TLS frame.
There is no mission adapter or remote tool for files, Git, processes or configuration.

Start with the [isolated Docker and Traefik trial](deploy/README.md).
The test and the two operator templates have separate entry points.

The separate [review handover](HANDOVER.md) has its own rules and service.

## Follow one ping

The reader is an operator or reviewer asking who can report a fresh answer.
[PingGateway.ping](src/main/kotlin/org/evoleq/breed/bridge/PingGateway.kt) takes ownership of a fresh caller
socket and a function that transfers one already connected client socket or
returns null. Each operator-owned gateway serves one explicit route.

1. The desktop path reserves the slot before authenticating the caller and reading one bounded
   [frame](src/main/kotlin/org/evoleq/breed/bridge/Frames.kt). The service checks a single
   [bearer credential and nonce](src/main/kotlin/org/evoleq/breed/bridge/PingHttp.kt)
   before reserving the slot, with the target fixed at startup.
2. Both adapters use PingRelay. Check the target, take one authenticated
   connection or reject as offline, and recheck the pins and their validity.
   The [service inbox](src/main/kotlin/org/evoleq/breed/bridge/ResponderInbox.kt)
   authenticates before replacing a waiting connection. Only the
   gateway generates the challenge, using 32 random bytes from `SecureRandom`.
3. [preparePing, answerPing and verifyPing](src/main/kotlin/org/evoleq/breed/bridge/Ping.kt) are pure.
   The client independently checks the gateway, local identity and time.
   The gateway checks the authenticated route, claimed client, challenge
   and observation time. The transport uses five seconds within the protocol
   limit of 30 seconds. Clocks must agree. The deadline is exclusive.
4. Commit by changing `PENDING` to `COMMITTED` atomically before writing a
   reply with the caller's original correlation value. A prior `revoke()`
   prevents this commit and all later calls. Revocation after commit cannot
   retract a reply. Close the consumed connection on every path. The slot is released
   on failure or completion unless revoked.

The live challenge exists in one call frame. Exactly one reply is read and
the connection closes. Repeating pure verification preserves the result.
Reusing a caller nonce initiates a fresh ping. An old responder reply fails
against its new challenge. No success cache or retry exists. Faults after
commit can leave delivery uncertain. Restart discards pending calls. The
operator must restore current pin and revocation policy before accepting new
connections. Revocation prevents future commits and does not interrupt a
blocking read. The host owns cancellation by closing sockets.

## Trust and wire boundary

[GatewayRoute and LocalEndpoint](src/main/kotlin/org/evoleq/breed/bridge/MutualTls.kt) are separately injected
by the two operators before connection setup. Each requires distinct,
currently valid leaf certificates for its roles. Supply fresh, connected,
unhandshaken JSSE sockets from a trusted host context with managed keys
and trust anchors. Never accept pins or identities from a message. The
adapter requires TLS 1.3, client authentication on incoming sockets, outbound
endpoint identification, and matching local and remote certificates. The
host supplies the gateway hostname. Changing pins means revoking the old
route and creating a new one. No private keys, live endpoints, workspace
paths or operator policies belong in source, images, output or logs.

Each direction carries one ASCII line, at most 320 bytes before LF. Spaces
separate fields. Any unexpected verb, field count or invalid value rejects
the frame. The caller sends `PING/1 target correlation`. The client receives
`CHALLENGE/1 target challenge issuedAt deadline`. Both replies use
`PONG/1 target nonce observedAt` with the corresponding nonce. Timestamps
use the JDK Instant format. Only an authenticated success yields a reply.
Failures close the connection and return a typed local rejection. The new
transport reasons extend `PingFailure`. Recheck exhaustive consumers when
adopting this experimental version.

## Evidence and limits

- [Protocol scenarios](src/test/kotlin/org/evoleq/breed/bridge/PingTest.kt) cover immutable configuration,
  invalid inputs, wrong peer, time boundaries and repeatable verification.
- [Transport scenarios](src/test/kotlin/org/evoleq/breed/bridge/TransportTest.kt) follow an accepted call and
  replay, wrong or absent credentials, unauthorized actions, malformed and
  oversized frames, offline, timeout, concurrent use and revocation before
  publication. The same valid answer must fail after revocation. Payload
  validation alone cannot decide that case.
- [Loopback fixture](src/test/kotlin/org/evoleq/breed/bridge/Loopback.kt) uses the JDK's keytool to generate
  short-lived synthetic identities. Only the tests run keytool. The fixture
  removes temporary key stores and uses no operator credentials.
- [Service scenarios](src/test/kotlin/org/evoleq/breed/bridge/ServiceTest.kt) load throwaway
  identities from disk. They exercise the HTTP boundary and outbound TLS client,
  failed authentication, a wrong peer, one live answer and subsequent offline rejection.

Run `gradle :bridge:check` with JDK 21. When Node is on PATH this includes
the [desktop interop test](src/test/kotlin/org/evoleq/breed/bridge/DesktopInterop.kt).
The standalone `bash scripts/test-kotlin.sh` exercises the JDK suite only.
Gradle stages the test classes, module JAR
and runtime dependencies in `bridge/build/ping-smoke` and runs that payload.
For an optional Linux Docker check use the [launcher](../scripts/bridge-smoke.sh)
with an independently reviewed, already present JDK 21 image referenced by
repository and SHA-256 digest. The operator owns image provenance, platform,
local Docker context and staging directory. Review before running.

```sh
bash scripts/test-bridge-smoke.sh
gradle :bridge:stagePingSmoke
bash scripts/bridge-smoke.sh --plan "$JDK_IMAGE"
bash scripts/bridge-smoke.sh --run "$JDK_IMAGE"
```

[The launcher test](../scripts/test-bridge-smoke.sh) compares planned and
captured arguments using a fake CLI. A real container run is a separate
check. The plan disables pulls and external networking, publishes no ports,
drops capabilities, uses a non-root UID, sets resource bounds and mounts
only the staged test directory read-only. Scratch space is a limited tmpfs.
There is no mission directory, Docker socket or host credential mount.

## Design and remaining gates

One explicit route and an atomic slot keep storage constant per gateway.
Decoding is linear in the bounded frame length. Runtime cost of fresh TLS
connections remains unmeasured. ToolKit [Flow](https://github.com/evoleq/toolkit/blob/801b9046a9741eb2a1fd45482453d9de2b69bc6a/toolkit-evolution/src/commonMain/kotlin/evoleq/toolkit/evolution/Flow.kt)
describes transitions and [Store](https://github.com/evoleq/toolkit/blob/801b9046a9741eb2a1fd45482453d9de2b69bc6a/toolkit-store/src/commonMain/kotlin/evoleq/toolkit/store/Store.kt)
pairs storage with dispatch. Neither supplies the atomic commit needed here.
The [typed graph study](https://github.com/evoleq/toolkit/tree/af08af04de0faf3d42a4336f300b17d2bdcb6ace/toolkit-serialization/src/commonTest/kotlin/evoleq/toolkit/serialization/graph/typed)
is test-only. Revisit projections when multiple routes need inspection.
Graph reachability grants no authority.

| Risk | Required before exposure |
| --- | --- |
| Stolen credentials or compromised caller | Operator trust provisioning, tested rotation and durable revocation, per-caller quotas and sanitized audit events. |
| Compromised gateway or plugin | Independent local policy and stop control. A compromised gateway can fabricate caller-facing answers. No sensitive operations or authority from project text. |
| Slow traffic and interruption | The service image sets HTTP limits and socket timers. Verify scheduling, serial handshake contention, cancellation and overload behavior under realistic load. |
| Host compromise | Independently review runtime isolation, outbound-only client connectivity, secret storage, routing and least privilege. |

Loopback and isolated container tests leave desktop installation, enrollment,
remote connectivity and deployment unverified. Independent review and human
approval remain open.

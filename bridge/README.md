# Breed Bridge · local ping experiment

**Draft for review.** Only tests open a listener, on IPv4 loopback.
The [desktop MCP adapter](desktop/README.md) runs over stdio. It answers a
local ping or acts as a caller on an explicitly configured gateway route.
There is no gateway daemon, public endpoint, deployment, mission adapter or
remote tool for files, Git, processes or configuration. Breed keeps mission authority.

## Follow one ping

The reader is an operator or reviewer asking who can report a fresh answer.
[PingGateway.ping](src/main/kotlin/org/evoleq/breed/bridge/PingGateway.kt) takes ownership of a fresh caller
socket and a function that transfers one already connected client socket or
returns null. Each operator-owned gateway serves one explicit route.

1. Reserve the only slot. Authenticate the caller and read one bounded
   [frame](src/main/kotlin/org/evoleq/breed/bridge/Frames.kt). Check the target before touching the client.
2. Take the waiting outbound connection, or reject as offline. Authenticate
   its responder against the certificate bound to this route. Only the
   gateway generates the challenge, using 32 random bytes from `SecureRandom`.
3. [preparePing, answerPing and verifyPing](src/main/kotlin/org/evoleq/breed/bridge/Ping.kt) are pure.
   The client independently checks the gateway, local identity and time.
   The gateway checks the authenticated route, claimed client, challenge
   and observation time. The transport uses five seconds within the protocol
   limit of 30 seconds. Clocks must agree. The deadline is exclusive.
4. Commit by changing `PENDING` to `COMMITTED` atomically before writing a
   reply with the caller's original correlation value. A prior `revoke()`
   prevents this commit and all later calls. Revocation after commit cannot
   retract a reply. Close both sockets on every path. The slot is released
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
The [typed graph study](https://github.com/evoleq/toolkit/tree/7d3fd76be95196037e232e0add8650037bf57152/toolkit-serialization/src/commonTest/kotlin/evoleq/toolkit/serialization/graph/typed)
is test-only. Revisit projections when multiple routes need inspection.
Graph reachability grants no authority.

| Risk | Required before exposure |
| --- | --- |
| Stolen credentials or compromised caller | Operator trust provisioning, tested rotation and durable revocation, per-caller quotas and sanitized audit events. |
| Compromised gateway or plugin | Independent local policy and stop control. A compromised gateway can fabricate caller-facing answers. No sensitive operations or authority from project text. |
| Slow traffic and interruption | Five seconds per socket read and the challenge deadline do not bound total handshake, drip feeding, socket acquisition or writes. Add host-owned total deadlines, cancellation and overload controls. |
| Host compromise | Independently review runtime isolation, outbound-only client connectivity, secret storage, routing and least privilege. |

Loopback tests leave actual desktop installation, enrollment, remote
connectivity and deployment unverified. Independent review and human
approval remain open.

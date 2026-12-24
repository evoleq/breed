# Breed Bridge — protocol slice 0a

**Experimental. Not a network service and not approved for deployment.**

Bridge is an optional transport boundary. The Breed kernel and existing runner
remain independent of it. The adopting environment owns configuration and
credentials; the transport does not own mission state or human approval.

## Contract

The first, dependency-free JVM slice contains only a deterministic ping:

1. `preparePing`: the server's injected routing policy permits the target.
2. `answerPing`: the client checks its own injected identity and the time window.
3. `verifyPing`: the server checks its policy, the authenticated transport peer,
   the claimed client, the nonce and the observation time against the request.

The caller provides time explicitly. A request is valid in `[issuedAt, deadline)`
with a maximum lifetime of 30 seconds; this experiment allows no clock skew.
The nonce is bounded correlation data, not authentication. The peer argument
must eventually come from verified credentials at the transport boundary.
This slice has no credential verification, nonce generator, pending-request
store, socket, HTTP endpoint, configuration loader or executable service.
Pure verification intentionally does not consume a request: repeating it can
succeed. A transport must bind a fresh challenge to a single live request and
consume the pending request atomically before reporting success. An expired,
missing or disconnected client must not yield a cached success.

## Embedding and local authority

Inject `ServerConfig` and `ClientConfig` separately from the trusted service and
client environments. They describe only the identity/routing policy of this
slice. The server requires a nonempty explicit set of distinct allowed clients
and copies it. The client cannot be retargeted by a request. Future startup
adapters must validate configuration, including credentials, before starting
listeners or connections; fail closed on missing or invalid values.

No real hostnames, endpoints, credentials, deployment files, private policies
or logs belong in this module or in a container image. Operator-owned secret
files or a secret store must supply credentials. The client must be able to
stop independently of the gateway. A later Breed adapter must use existing
mission/claim/approval contracts, not a second authority.

## Threat model and release gates

These are requirements for a future transport, not implemented guarantees.

| Threat | Required control before network use |
| --- | --- |
| Unauthenticated or wrong peer | Established TLS and separate scoped caller/client identities; bind the verified identity to the exact route. |
| Stolen or revoked credentials | External secret management, rotation and revocation; no secrets in responses or logs. |
| Replay or delayed response | Fresh server-generated challenge, bounded deadline, atomically consumed pending request, disconnect/timeout failure, no cached success. |
| Compromised gateway or plugin | Client-local deny-by-default policy, independent approval for future sensitive effects; transport TLS alone does not establish end-to-end authorization. |
| Malformed or excessive traffic | Strict parsing, payload and concurrency bounds, rate limits and resource cleanup. |
| Container or host compromise | Non-root least-privilege services, no Docker socket, no unnecessary mounts or network access; only outbound client connections. |
| Prompt injection or untrusted project data | Never treat text or tool output as authorization; no generic remote shell. |

Before exposure, independently review the threat model and authentication
choice; verify secret injection, identity isolation, revocation, replay,
timeout, offline-client and input-limit scenarios at the real transport
boundary. Do not expose file, Git, process or mission tools in the ping slice.
No merge, deployment or expansion of capabilities follows from green tests.

## Verification

`gradle :bridge:check` uses the repository's existing executable-test pattern.
The scenarios are also included in `scripts/test-kotlin.sh`.
They exercise the normal workflow and explicit rejection paths with synthetic
identities and clocks. No LLM, real credentials or network calls are needed.
The identity supplied in a test is a fixture, not a security receipt.

The reader needs only the injected policy, request/reply contracts and the
three functions to understand the operation. Ordinary typed functions suffice
for this stateless slice. ToolKit's Reader, Flow and Result were considered:
there is no interpreter or evolving domain state here, and protocol rejections
are a closed domain vocabulary, not a general exception or HTTP result.
Do not introduce a dependency or a parallel workflow framework just for this
slice; reassess existing ToolKit structures when an actual composition needs
those semantics.

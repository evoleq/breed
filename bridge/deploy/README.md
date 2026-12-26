# Testing the bridge services

The operator can verify the route on a disposable Linux Docker network before
selecting any live credentials, ingress or destination. Run at the repository root
with a local Docker Engine, Compose v2 or newer, Bash, OpenSSL and BuildKit.

```sh
bash scripts/test-bridge-containers.sh
```

[The trial](../../scripts/test-bridge-containers.sh) fetches public base images
and build dependencies. It builds from an [allowlisted context](Dockerfile.dockerignore).
Only the module JAR and runtime dependencies enter the [service image](Dockerfile).
It generates one-day test identities below a private temporary directory.
After a normal exit, the containers, internal network, test image tag and temporary
directory are removed. Pulled images and build cache may remain. An interrupted
host can leave test resources behind. Inspect the specific trial project before
cleaning up. The trial requires no operator keys, Docker socket mount or host ports.

[Compose](compose.test.yaml) starts a separate Traefik with a [file provider](routes.test.yaml).
It uses test DNS aliases on one isolated network. The Docker provider is disabled
for these containers with labels. No ACME, public DNS or external proxy is involved.

| Check in the [probe](probe.py) | Expected observation |
| --- | --- |
| HTTPS before the responder starts | Valid caller gets 503, invalid caller gets 401 |
| Same entry point, second DNS name | TCP passthrough carries a mutually authenticated outbound TLS connection |
| Two POSTs with different nonces | Two 200 replies, each with its own correlation and the responder's UTC time |
| Four unfinished HTTP requests sent directly to the gateway | Closed within seconds, then the gateway answers again |
| Stop the responder, repeat the last nonce | No success. A stale connection can fail with 502 once, then 503 |

The [JVM scenarios](../src/test/kotlin/org/evoleq/breed/bridge/ServiceTest.kt)
also check that an invalid call or an unauthenticated replacement leaves an
already waiting peer usable. Closing a client interrupts its idle socket and
prevents reconnect. A remote disconnect alone cannot establish a trusted reply.

## Operator contract for a later two-host trial

The [gateway](compose.gateway.yaml) and [client](compose.client.yaml) are
separate templates. The test only runs `compose config --quiet` on these two
files with synthetic values. It never starts either operator stack. The gateway
requires the explicit `ingress` profile for a normal stack start. The files for
[MCP](../../bridge-mcp/deploy/README.md) are checked the same way. No service
publishes a host port. Use distinct project names on separate hosts.

| Variable | Scope and meaning |
| --- | --- |
| `BRIDGE_IMAGE` | Both. Reviewed, locally available image built from the same revision. Pulls disabled. |
| `BRIDGE_TARGET` | Both. One matching client ID. Lowercase letter followed by up to 62 lowercase letters, digits or hyphens. |
| `BRIDGE_CREDENTIALS` | Both. Absolute, role-specific directory mounted read-only. Only the operator and container UID 65532 should be able to read it. |
| `BRIDGE_CLIENT_NAME` | Both. Exact DNS name in the gateway leaf SAN. The client sends SNI and dials port 443. |
| `BRIDGE_HTTP_NAME` | Gateway. Different exact DNS name for the HTTPS caller. |
| `BRIDGE_TRUSTED_NETWORK` | Gateway. Existing network with trusted ingress peers only. |
| `BRIDGE_ENTRYPOINT`, `BRIDGE_RESOLVER` | Gateway. Existing TLS entry point name and HTTPS certificate resolver name. |

Only the operator can supply these values. Use validated DNS names without
wildcards or rule syntax. Keep all operator settings outside source control.
Verify the actual proxy's entry point, Docker provider, router names, request
header redaction and resolver policy before considering activation. The HTTP
route terminates TLS at the proxy and forwards to port 8080. The bearer token
crosses this private hop in cleartext. Use a dedicated trusted backend network
or protect that hop separately. The second route matches only the client name
and passes TLS through to port 9443. Certificate issuance for the HTTP route
does not provision the private responder channel.

Each role needs one local PKCS12 private key entry in `identity.p12`, its
nonempty password in `password` and exactly one pinned public certificate of
the opposite role in `peer.pem`. Generate keys separately on their owning hosts.
Use distinct keys, appropriate serverAuth or clientAuth usage, current clocks
and independently verify the exchanged public certificate fingerprints.
The gateway alone also reads `token`, 32 random bytes encoded as 64 lowercase
hex characters. Only the trusted server-side caller gets a copy of that token.
Never use a browser-visible variable, image layer, command argument, label or
request parameter for a secret. Do not copy the disposable trial credentials.

The caller sends `POST /v1/ping` with a single Bearer authorization header,
`Content-Type: text/plain` and a fixed-length ASCII nonce matching
`[A-Za-z0-9_-]{1,128}`. A success contains `status=ok`, `via=bridge`, the same
`nonce` and `observedAt` from the client. Check all four before reporting
success. No automatic replay. HTTP 409 means busy, 503 unavailable, 502 failed
exchange and 504 a read timeout. The hosted MCP site needs its own server-side
adapter and independent authorization before it can call this route.

## Lifetime and recovery

The gateway owns one pending call and one authenticated waiting responder.
An authenticated replacement closes the old waiting socket. The service arms
close timers of 6 seconds for handshake, 45 seconds for waiting and 6 seconds
for a claimed connection. The challenge itself expires after 5 seconds.
The outbound socket has a 65-second watchdog, a fresh connection after each
success and a 1 to 15 second backoff after failures. These are engineering
limits. DNS resolution, scheduling and a stalled operating system can delay
completion. The gateway accepts handshakes serially, so a slow peer can delay
others. Idle rotation causes brief windows without a waiting responder.

Keep automatic restart off. To withdraw access, disable the ingress, stop the
gateway and client, revoke the token and replace affected credentials before
any restart. In-flight delivery can be uncertain after commit. For rollback
use a previously reviewed image with current credentials, never restore revoked
keys. No mission data migration is involved. Independent review, resource
limits under load, durable revocation, redacted audit and recovery drills
remain prerequisites for public operation.

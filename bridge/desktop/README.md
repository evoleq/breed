# Desktop ping

An optional local [stdio plugin](plugin/mcp.json) with one tool. Requires
a trusted Node.js runtime (22 or later recommended) on the desktop host.
It uses only built-in modules. No npm installation, remote script, Docker
daemon or open port is needed for the local path.

The [repo marketplace](../../.agents/plugins/marketplace.json) lists the
plugin as available for manual installation. Review the [manifest](plugin/plugin.json)
and source before installing on a supported desktop. Follow the
[local marketplace instructions](https://developers.openai.com/plugins/build/plugins)
for your host. Use a local thread. Installation and host permissions are
separate from the process tests below.

## One explicit choice per call

[breed_ping](plugin/server.mjs) accepts only `via` and a correlation nonce
of 1 to 128 ASCII letters, digits, underscores or hyphens. Treat the nonce as
public. The tool echoes it in the result. Two example argument objects follow.

```json
{"via":"desktop","nonce":"check-1"}
```

```json
{"via":"bridge","nonce":"check-1"}
```

- **desktop** reads the local clock and returns the status of this MCP process.
  It cannot attest a hostname or prove another machine is online.
- **bridge** uses one [operator-bound route](plugin/route.mjs) to the
  [gateway](../README.md). A fresh random wire correlation replaces the
  argument nonce on the network. The gateway independently challenges the
  responder. Only a pinned, matching reply observed during this call can
  return success. There is no local fallback on a missing or failed route.

Both results include `status`, `via`, `nonce` and UTC `observedAt`. An
MCP protocol ping only checks the local session. The tool offers no other
operations or selectors for hosts, credentials, files, commands or missions.

## Operator boundary

With no route settings the process starts locally and the bridge path returns
`BRIDGE_DISABLED`. A partial configuration fails startup. For a managed test,
inject all seven values into the process environment outside the package.

| Variable | Local owner supplies |
| --- | --- |
| `BREED_PING_HOST` | DNS name or IP matching the gateway certificate |
| `BREED_PING_PORT` | TCP port |
| `BREED_PING_TARGET` | Allowed client identifier |
| `BREED_PING_CA` | Absolute path to trusted PEM CA material |
| `BREED_PING_GATEWAY_CERT` | Absolute path to the pinned gateway leaf certificate |
| `BREED_PING_CALLER_CERT` | Absolute path to the caller leaf certificate |
| `BREED_PING_CALLER_KEY` | Absolute path to the protected caller key |

Keep private keys in operator-controlled, read-only files. Never package
real paths, targets or keys. Check how the actual host passes environment
values before enabling the remote path. Restart after rotation. The adapter
trusts the operator and its local MCP host. It cannot authenticate the human
using that host. Network trust still requires server enrollment, the
independently configured client and all [transport gates](../README.md).

The process accepts newline-delimited JSON-RPC messages up to 16 KiB, one
remote call at a time and an eight-second total caller timeout. Cancellation
or EOF closes the socket and discards its pending result. Disconnects,
identity mismatch and malformed replies report `BRIDGE_UNAVAILABLE` without
provider diagnostics. A lost response cannot be retried automatically.

## Executable evidence

```sh
node --test bridge/desktop/test.mjs bridge/desktop/tls-test.mjs
gradle :bridge:desktopPingTest
```

[Process tests](test.mjs) start the declared server and check both paths,
input bounds and secret isolation. [TLS tests](tls-test.mjs) use OpenSSL
only to generate temporary credentials for a synthetic local peer. The
[JVM integration](../src/test/kotlin/org/evoleq/breed/bridge/DesktopInterop.kt)
launches [the same caller](interop.mjs) against PingGateway and answerOnce.
Tests supply temporary identities exclusively. No public service is contacted.

The adapter reuses the bounded line contract to avoid another JVM or a
packaged native dependency at desktop startup. That costs a second wire
reader and a limited MCP implementation. Check the cross-runtime test on
any frame change. Revisit an SDK before adding methods or another transport.

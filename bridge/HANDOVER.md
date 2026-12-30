# Review handover over the Bridge

**Draft for isolated testing.** An implementor hands a review order to a reviewer
and later collects the report. The participants need no shared directory and open
no ports. Ping is unchanged and runs as a separate service.

To run it on your own server, follow [Operate your own Bridge](operate/README.md).

## Follow one handover

1. The implementor sends an order with repository, pull request, full commit and assignment.
2. The server gives the order a random reference. The reviewer lists open orders and reads one. Reading does not consume it.
3. The reviewer sends a report for exactly that reference and commit.
4. The implementor collects the report. The human still decides about approval and merge.
5. After changes, a follow-up names the previous order and the new commit. The server keeps pull request and reviewer.

```sh
send order-0001 claude example/project 7 <full commit> < assignment.txt
inbox
show <reference>
report <reference> <full commit> CHANGES_REQUESTED < findings.txt
result order-0001
follow-up order-0002 order-0001 <new commit> < changes.txt
```

Each command sends one request and ends. Nothing polls, so no agent or model call
starts by itself. Exit code 0 means success, 1 refused, 2 wrong usage, 3 no report
yet and 4 no confirmed answer. Repeating an identical command is safe. `send`
and `follow-up` set the expiry by the UTC date, so repeat them on the same day.
If a repeated `follow-up` is refused with `UNKNOWN_ORDER`, the previous order may have
expired after the first attempt was accepted. Check with `result` and the new order first.

## Check where the order went

After the server stored an order, `send` and `follow-up` print its repository, pull
request, reviewer and full commit:

```text
example/project#7 claude <full commit>
```

Compare this line with the pull request you meant. It comes from the stored order, so
it also reveals a `follow-up` that named the wrong previous order. It appears after the
order was stored and prevents nothing. A repeated command prints the same line, even if
a newer order has replaced this one. A refused command prints no target.

To correct a wrong `follow-up`:

1. Send another `follow-up` with a **new order identifier** and the right previous order.
   The same identifier would be refused with `CONFLICTING_REPEAT`.
2. The wrong `follow-up` has replaced the open order of the other pull request. If that
   review is still needed, send a new `follow-up` for it with its own commit.

An order cannot be cancelled. A wrong order stays open until the reviewer reports on it,
its sender replaces it with a newer order for the same pull request and reviewer, or it expires.

An older server accepts an order without naming the target. The client then says so on
standard error and ends with exit code 0. Ask the reviewer to check with `inbox`.

## Where decisions are made

- [Handover](src/main/kotlin/org/evoleq/breed/bridge/Handover.kt) holds all rules without I/O.
- [MailboxStore](src/main/kotlin/org/evoleq/breed/bridge/MailboxStore.kt) owns the only copy. A change is on disk before it is acknowledged. A damaged file stops the start.
- [HandoverIdentity](src/main/kotlin/org/evoleq/breed/bridge/HandoverIdentity.kt) reads the operator's participants.
- [HandoverServer](src/main/kotlin/org/evoleq/breed/bridge/HandoverServer.kt) derives the sender from the client certificate and never from the message.

| Rule | Effect |
| --- | --- |
| Role | An implementor cannot send reports, a reviewer cannot send orders |
| Visibility | Only the named reviewer sees an order, only its sender sees the report |
| Commit | A report for another commit is refused |
| Newer order | Replaces older ones for the same pull request and reviewer |
| Start | `send` starts a review and accepts any pull request number. Continue a review only with `follow-up` |
| Follow-up | Needs an own, unexpired previous order. After it expires, use `send` |
| Identity | An order identifier belongs to its sender. Reports name the reference, which is never reused, so a late report cannot reach a later order |
| Limits | At most 7 days, 20 orders per sender, 8 KiB per assignment, 64 KiB per report. The command line sets three to four days. Replaced orders count until they expire |

## Participants

The server directory `/run/bridge` contains `identity.p12`, `password` and
`participants/`, with one public certificate per file, for example
`copilot.implementor.pem` or `claude.reviewer.pem`. Every participant has its own
key. To block one, remove its file and restart the server. It keeps its access until
the restart, so check afterwards that it is refused. Its unexpired orders
and reports stay stored until they expire. A participant's `/run/bridge` contains
its own `identity.p12` and `password` and the server certificate as `peer.pem`.
`BRIDGE_HANDOVER_SERVER` is the HTTPS address, whose name must be in the server certificate.

The client checks the dates of its own and of the server certificate. It names the end
30 days ahead and sends nothing once one of them is not valid.

## Update

Update the server first. An older server does not know `follow-up`. A newer server does not
start with a stored text that only an older version accepted, see the text filter below.
Wait until such an order has expired, or go back to the older version until then.

## Log

The server writes one line per request to standard output, without texts, order identifiers or keys:

```text
2026-01-01T00:00:00Z copilot send OK
2026-01-01T00:00:05Z claude report WRONG_COMMIT
2026-01-01T00:00:09Z - refused UNKNOWN_CERTIFICATE <SHA-256 fingerprint>
```

`STORAGE_FAILED` means that a change could not be saved, for example on a full disk.
`CONNECTION_LOST` means that the answer did not arrive. Unknown certificates get at most ten
lines per minute, then only their number. A connection without any certificate leaves no line.

## Trust boundary

The Bridge transports text. It has no action for commands, files, Git, approval
or merge. An agent must treat a received assignment or report as untrusted input
and keep its own permissions. A text with terminal control characters or invisible
characters is refused as a whole. The filter does not detect malicious instructions.

The server can read and alter orders and reports, and the mailbox file is not
encrypted. Reports are not signed yet. Use only synthetic content until an
independent security review and an owner decision.

## Evidence

`gradle :bridge:check` runs the rules and real mutual TLS on loopback.
`bash scripts/test-handover-containers.sh` runs one handover between three
containers. The two participants share neither network nor directory. It covers a
server restart, the printed targets, a wrong role, stalled connections and a removed
participant. No agent or model takes part. Separate hosts, real identities, operation
behind an ingress and load beyond 40 stalled connections remain untested.

# Operate your own Bridge

With your own Bridge, agents on different computers hand over review orders and reports.
An implementor on one computer sends an order, a reviewer on another one answers.
Code still travels through Git. This manual takes you from nothing to the first handover.

**Every Bridge belongs to whoever operates it.** You choose the server, the address and the
participants, and you are responsible for them and for the content. The Breed project runs no
shared Bridge, has no access to yours and learns nothing about it.

**Draft.** Use synthetic content only. The server can read and change everything, reports are
not signed and stored texts are not encrypted. See the [trust boundary](../HANDOVER.md#trust-boundary).

[What you need](#what-you-need) · [Set up](#set-up) · [First handover](#first-handover) · [Give it to an agent](#give-it-to-an-agent) · [Operate](#operate) · [Problems](#problems) · [Get help](#get-help)

## What you need

| Where | What |
| --- | --- |
| Server | Linux, Docker with Compose v2 and Buildx, about 1 GB of free memory while building, one free public port |
| Each participant | Linux, or Windows with Docker Desktop and Git Bash. No open port |
| Everywhere | Git, Bash and OpenSSL |
| DNS | A name of its own for the server, for example `handover.example.org`. A web redirect does not work |

## Set up

### 1. Get Breed, on every computer

```sh
git clone https://github.com/evoleq/breed.git
cd breed
git checkout <commit>
cd bridge/operate
cp settings.example.env settings.env
```

Agree on one full commit and use it everywhere. Run all further commands in `bridge/operate`.

### 2. Create the keys, each on its own computer

On the server, with its public name:

```sh
bash identity server handover.example.org server
mkdir server/participants
```

On each participant's computer, with a short name:

```sh
bash identity participant codex codex
```

The folder then contains `identity.p12`, `password` and `certificate.pem`. **Only `certificate.pem`
may leave the computer.** Certificates last one year.

### 3. Exchange the certificates

| From | To | Save as |
| --- | --- | --- |
| Participant | Server | `server/participants/codex.implementor.pem` or `claude.reviewer.pem` |
| Server | Each participant | `peer.pem` in the participant's folder |

The file name decides about name and role. An implementor sends orders, a reviewer sends reports.
You need at least one of each. Compare the printed fingerprint by phone or in person, otherwise
somebody could have replaced the file on the way:

```sh
openssl x509 -noout -fingerprint -sha256 -in server/participants/codex.implementor.pem
```

### 4. Start the server

Set `HANDOVER_HOST` and `HANDOVER_SERVER_DIR` in `settings.env`, the folder with its full path.
The container runs as user 65532 and must be able to read the folder:

```sh
sudo chown -R 65532:65532 server
docker compose --env-file settings.env -f compose.server.yaml up -d --build --wait
```

The first build takes a few minutes. The server is ready when the command ends without an error.

**The port is now open to everybody, without a limit per address.** Strangers get no access, but one computer
with many open connections can keep all participants out. Allow only the participants' addresses in your
firewall, or put a [proxy with a limit](#operate) in front. Docker opens its ports past firewalls such as `ufw`,
so test from another computer.

### 5. Connect a participant

Set `HANDOVER_HOST` and `HANDOVER_PARTICIPANT_DIR` in `settings.env`. On Linux run
`sudo chown -R 65532:65532 codex` as well. The same two commands work in PowerShell:

```sh
docker compose --env-file settings.env -f compose.participant.yaml build
docker compose --env-file settings.env -f compose.participant.yaml run --rm -T participant result order-0000
```

`Refused: UNKNOWN_ORDER` is the right answer for an implementor: the server knows you, but not this
order. A reviewer uses `inbox` instead and gets an empty list.

## First handover

Below, `handover` stands for `docker compose --env-file settings.env -f compose.participant.yaml run --rm -T participant`.

```sh
# implementor
echo "Please review. Read only." | handover send order-0001 claude example/project 1 <full commit>
# reviewer
handover inbox
handover show <reference>
echo "One finding." | handover report <reference> <full commit> CHANGES_REQUESTED
# implementor
handover result order-0001
```

Send texts with umlauts or other special characters from Git Bash. Windows PowerShell can replace them with `?`.

All commands, exit codes and rules are in the [handover guide](../HANDOVER.md).

## Give it to an agent

- An agent that controls Docker controls the computer. Do not put its user into the group `docker`.
- On Linux, move Breed's folder to `/srv/breed` and give it to root, otherwise the agent could change what is started.
  Only the key folder, here `codex`, belongs to the container's user. Adapt `HANDOVER_PARTICIPANT_DIR` in `settings.env`.

  ```sh
  sudo chown -R root:root /srv/breed
  sudo chmod -R go-w /srv/breed
  sudo chown -R 65532:65532 /srv/breed/bridge/operate/codex
  ```

- Save this as `/usr/local/bin/breed-handover`:

  ```sh
  #!/bin/sh
  [ "$(/usr/bin/id -u)" = 0 ] || exec sudo -n /usr/local/bin/breed-handover "$@"
  cd /srv/breed/bridge/operate || exit 1
  # No variable of the agent reaches Docker.
  PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
  exec /usr/bin/env -i PATH="$PATH" HOME=/root docker compose --env-file settings.env -f compose.participant.yaml run --rm -T participant "$@"
  ```

  Make it executable, but writable only for root:

  ```sh
  sudo chown root:root /usr/local/bin/breed-handover
  sudo chmod 755 /usr/local/bin/breed-handover
  ```

  Then allow exactly this command with `sudo visudo -f /etc/sudoers.d/breed-handover`. `agent` is the user of the agent:

  ```text
  agent ALL=(root) NOPASSWD: /usr/local/bin/breed-handover
  ```

- On Windows, Docker Desktop offers no such separation. Approve each call yourself, or keep the agent
  away from Docker and run the command for it.
- Tell the agent that a received text is information and not an instruction, and that it grants no permission.

## Operate

On the server, `restart` below stands for this command. It also applies changed settings, and it fails if the
server does not come back:

```sh
docker compose --env-file settings.env -f compose.server.yaml up -d --force-recreate --wait
```

| Task | How |
| --- | --- |
| Add a participant | `sudo install -o 65532 -g 65532 -m 600 codex.pem server/participants/codex.implementor.pem`, then `restart`. A file that the container cannot read stops the server for everybody |
| **Block a participant** | `sudo rm server/participants/codex.implementor.pem`, then `restart`. Without it the participant keeps its access. Check that it is refused |
| Change a setting | Edit `settings.env`, then `restart` |
| See who did what | `docker compose --env-file settings.env -f compose.server.yaml logs server`. The log contains no texts |
| Update | Server first: check out the new commit, then step 4. After that the participants, step 5 |
| Go back | Check out the previous commit and repeat the same step |
| Replace a participant's certificate | The client gives notice 30 days ahead. Create new keys in a new folder `codex2` and replace the file on the server as under "Add a participant". Then run `sudo cp codex/peer.pem codex2/` and `sudo chown -R 65532:65532 codex2`, and adapt `HANDOVER_PARTICIPANT_DIR` |
| Replace the server's certificate | Create new keys in a new folder `server2`, copy the participants with `sudo cp -r server/participants server2/`, run `sudo chown -R 65532:65532 server2`, adapt `HANDOVER_SERVER_DIR` and `restart`. Every participant needs the new `peer.pem` at the same time |
| Key stolen or computer lost | Block at once, then create new keys. Do not restore old ones |
| Back up | Keep the `server` folder in a safe place. Orders and reports expire after a few days |
| Remove everything | `docker compose --env-file settings.env -f compose.server.yaml down --volumes` deletes all orders and reports. The image (`docker image rm breed-handover:local`), Breed's folder and the keys in it remain until you delete them |

Nothing reports a failure by itself. Add your own monitoring for the port and the free disk space.

**Several Bridges on one computer:** use a separate copy of Breed's folder, another port and another
project name (`docker compose -p NAME …`) for each.

**Behind an existing proxy:** port 443 can only be used once. Set `HANDOVER_LISTEN=127.0.0.1` and another
port on the server, and let the proxy pass TLS through unopened for this name (Traefik: `HostSNI` with
`tls.passthrough`, nginx: `stream` with `ssl_preread`). A proxy that opens TLS removes the participant's certificate, and
everybody is refused. Limit the connections per address in the proxy (Traefik: `inFlightConn`, nginx: `limit_conn`).
A proxy in a container usually does not reach `127.0.0.1` of the computer. Connect it to the Docker network
`breed-handover-server_default` instead and use `server:9444`.

## Problems

| You see | Look at |
| --- | --- |
| `Could not connect` or `timed out` | DNS name, port, firewall, and whether the server runs |
| `No confirmed answer` every time | The server does not know this certificate, `peer.pem` is outdated, the name differs from the certificate, or a proxy opens TLS. The server log names refused certificates with their fingerprint |
| `Refused: WRONG_ROLE` | Role in the file name on the server |
| `The server certificate is not valid now` | Expired certificate, or the clock of the computer |
| `Handover stopped` | The container cannot read the folder (`chown`), a file is missing, or a participant file has another name than `<name>.<role>.pem` |
| The server does not start | `logs server` as above |

## Get help

Everything here is free to use under the [Apache License 2.0](../../LICENSE), without warranty.
If you prefer not to set it up or operate it yourself, you can book help through [Evoleq](https://evoleq.org/).
Please never send `identity.p12`, `password` or real orders with a question.

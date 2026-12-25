# Set up a host for the Claude pilot

Repeat these steps on every machine that runs pilot roles with Claude Code.
Everything runs in containers. The host needs Git, Bash and Docker with
Compose. This guide sets up a machine. To bring an agent or operator into a
mission, use [agent onboarding](agent-onboarding.md).

## Rules for several hosts

- **One mission, one host.** The journal and worktrees live in Docker volumes
  on that machine. Nothing synchronizes them or stops a second host from
  running the same mission.
- **Sign in on each host.** Never copy the sign-in volume. Hosts signed in
  with the same account share its usage limit.
- **Use the same Breed commit everywhere.** It pins the pilot and Claude Code.
- **Moving a mission is an operator change.** Follow the
  [shift procedure](operator-shift.md). It covers the journal and worktrees.

## 1. Check the host

```sh
git clone https://github.com/evoleq/breed.git
cd breed
git checkout BREED_COMMIT
bash scripts/check-claude-pilot.sh
```

The check builds the image, runs synthetic handoffs and starts the sandbox. It
needs no sign-in, calls no model and removes its own volumes. The first build
downloads its dependencies.

| Result | Meaning |
| --- | --- |
| `PASS Claude container handoffs` | Planning and review can run here. |
| `PASS implementation sandbox starts` | The host allows the sandbox that implementation turns need. |
| `BLOCKED implementation sandbox` | Use `run-read-only` only. AppArmor or a user namespace restriction is the likely cause. Do not work around it with `privileged` or added capabilities. |

The image contains the x64 build of Claude Code. The setup was tested on
Windows with WSL2. ARM hosts are untested.

## 2. Describe the mission

Create a private directory outside any repository, for example
`~/breed-missions/example`, with four files.

`pilot.properties` identifies the mission. Projects with the Gradle plugin can
use their generated file instead:

```properties
project=example
mission=example-01
verificationContract=example-v1
runtimeDirectory=/var/lib/breed/state/example/example-01
```

`execution.properties` configures the roles:

```properties
repository=/var/lib/breed-work/source
workspaceRoot=/var/lib/breed-work/worktrees
baseCommit=FULL_BASE_COMMIT
implementationBranch=pilot/example-01
provider=claude
claudeExecutable=/usr/local/bin/claude
model=claude-opus-5-6
reviewerInstructions=reviewer.md
implementorInstructions=implementor.md
```

`reviewer.md` and `implementor.md` contain the task and the limits for each
role. Start with a small task. The container user must be able to read all
four files. Keep credentials out of them.

## 3. Prepare the volumes and sign in

Run this from the Breed checkout. Use one Compose project name per mission and
keep it for every later command:

```sh
export BREED_PILOT_CONFIG="$HOME/breed-missions/example/pilot.properties"
export BREED_PILOT_EXECUTION_DIR="$HOME/breed-missions/example"
compose=(docker compose -p breed-example-01 -f compose.yaml -f compose.claude.yaml)
"${compose[@]}" build pilot
```

In Git Bash on Windows, also run `export MSYS_NO_PATHCONV=1` and write both
paths as `C:/Users/...`.

Copy the project into the work volume. The bundle carries only committed
history, so the container needs no Git credentials:

```sh
git -C /path/to/project bundle create - HEAD |
  "${compose[@]}" run --rm -T --entrypoint sh pilot -ec '
    cat > /tmp/source.bundle
    git clone -q /tmp/source.bundle source
    git -C source config user.name "Pilot operator"
    git -C source config user.email pilot@example.invalid
    git -C source branch pilot/example-01 FULL_BASE_COMMIT'
```

Sign in from an interactive terminal, then check the result:

```sh
"${compose[@]}" run --rm --entrypoint claude pilot auth login
"${compose[@]}" run --rm -T --entrypoint claude pilot auth status
```

Each mission has its own volumes, so each one needs its own sign-in.

## 4. Run the first mission

```sh
pilot() { "${compose[@]}" run --rm -T pilot /config/pilot.properties "$@"; }
pilot status
pilot run-read-only
```

This calls the model and uses the account's quota. The pilot stops at the
first human decision and prints its target. Read the plan, then approve that
exact target with a new decision ID:

```sh
pilot approve initial-plan TARGET
pilot run-read-only
```

`run-read-only` never starts an implementation. After approving the
implementation plan on a host that passed the sandbox check, use `pilot run`.
Verify the resulting commit outside the pilot.

If a turn fails or hits the usage limit, its claim can stay open. Do not start
it again blindly. Follow [runner recovery](runner.md).

## Remove a host

`docker compose down --volumes` deletes the journal, the worktrees and the
sign-in of that mission. Export the commits and evidence you need first.

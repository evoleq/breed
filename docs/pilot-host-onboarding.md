# Set up a host for the pilot

Repeat these steps on every machine that runs pilot roles. The examples use
Claude Code. [Codex](#use-codex) differs in a few settings. Everything runs in
containers. The host needs Git, Bash and Docker with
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
```

Linux hosts with AppArmor, such as Ubuntu and Debian, need one extra profile
before roles can start their sandbox. Load it once per machine. Windows and
macOS do not need it:

```sh
sudo install -m 644 docker/sandbox-apparmor /etc/apparmor.d/breed-sandbox
sudo apparmor_parser -r /etc/apparmor.d/breed-sandbox
```

Then run the check:

```sh
bash scripts/check-pilot-host.sh
```

The check runs synthetic missions with the pinned Claude Code and Copilot CLIs
and simulated models, up to commits from inside their sandboxes. It needs no
sign-in and removes its own volumes. The first run builds the images and
downloads dependencies.

| Result | Meaning |
| --- | --- |
| `PASS planning and review roles` | `run-read-only` works here. |
| `PASS Claude implementation sandbox` | Implementation turns can edit and commit in their worktree. Git configuration, the journal, the sign-in, other processes and the network stayed blocked. |
| `PASS Copilot implementation sandbox` | The Copilot fixture committed while its checked configuration, journal, authentication, process and network access attempts were blocked. |
| `BLOCKED …` | Use `run-read-only` only. Check the AppArmor profile and user namespace restrictions first. Do not work around it with `privileged` or added capabilities. |

Tested on Windows with WSL2 and, in CI, on Ubuntu 22.04 and 24.04 (x64) and
Ubuntu 24.04 (ARM). Debian, macOS and hosts that enforce SELinux are untested.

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
compose=(docker compose -p breed-example-01 -f compose.yaml -f compose.claude.yaml -f compose.sandbox.yaml)
"${compose[@]}" build pilot
```

`compose.sandbox.yaml` lets the roles start their sandbox. Leave it out if the
host check reported `BLOCKED`.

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

`run-read-only` never gives an agent write access. It can still start the
implementor's turn after the plan is approved or a review requests changes, and
that turn then cannot change anything. After approving the implementation plan
on a host that passed the sandbox check, use `pilot run`.
Verify the resulting commit outside the pilot.

If a turn fails or hits the usage limit, its claim can stay open. Do not start
it again blindly. Follow [runner recovery](runner.md).

## Use Codex

Use `compose.pilot.yaml` instead of `compose.claude.yaml` and set
`BREED_PILOT_CODEX_EXECUTABLE` to a trusted Linux Codex executable. The host
check then also tests the Codex sandbox. In `execution.properties`, set
`codexExecutable` and a Codex model, and remove `provider` and
`claudeExecutable`. Sign in with `--entrypoint /usr/local/bin/codex pilot login
--device-auth`. See the [MCP guide](bees-n-drones-mcp.md#run-the-two-local-roles).

## Use Copilot

The current Copilot integration is token-only. **Saved sign-in and a persistent
login volume are not supported**: the adapter creates a private CLI home for
each turn so that saved settings, permissions and hooks cannot broaden access.
Provide `COPILOT_GITHUB_TOKEN` securely to the pilot process, not in mission
files or source control. The role shell does not receive it. Do not pass
`GH_TOKEN`, `GITHUB_TOKEN` or `COPILOT_PROVIDER_*` as authentication.
This configuration targets GitHub.com; GitHub Enterprise Server is not supported
by this pilot. Its provider configuration requires a separate security decision.

For GitHub.com, use an account with Copilot access and a supported token. GitHub
documents fine-grained personal access tokens owned by the personal account with
the **Copilot Requests** account permission; classic personal access tokens are
not supported by Copilot CLI. See [GitHub's authentication guide](https://docs.github.com/en/copilot/how-tos/copilot-cli/set-up-copilot-cli/authenticate-copilot-cli).
Do not paste tokens into chat or put them in command arguments. Anyone with
Docker access on the host may be able to inspect container environment variables.
Actual GitHub authentication has not been validated by the synthetic host check.
When real use has been authorized, one way to provide the token from an
interactive Bash terminal without recording it in shell history is:

```sh
IFS= read -r -s -p 'GitHub.com Copilot token: ' COPILOT_GITHUB_TOKEN < /dev/tty
printf '\n'
export COPILOT_GITHUB_TOKEN
# Run the pilot commands in this shell, then remove the token from its environment.
unset COPILOT_GITHUB_TOKEN
```

An absent token can leave a claimed turn in an uncertain state; follow
[runner recovery](runner.md) rather than blindly retrying.

Use `compose.copilot.yaml` and `compose.sandbox.yaml`, with
`provider=copilot`, `copilotExecutable=/usr/local/bin/copilot` and a Copilot
model in `execution.properties`. Run the host check before implementation.
For mixed roles, put `compose.copilot.yaml` after `compose.pilot.yaml` and/or
`compose.claude.yaml`, and put `compose.sandbox.yaml` last. The Copilot image
also contains Claude; Codex still requires its separately supplied executable.
Configure each role's own provider and model as described in the
[runner guide](runner.md).

Copilot turns use a fresh process, disable custom instructions and hooks, and
limit tools by role. Implementation requires a linked Git worktree and a host
where the sandbox check passes; network access from role shell commands is
disabled. Managed Copilot policy hooks cannot be disabled safely, so a host
with files in `/etc/github-copilot/policy.d` is rejected. An unavailable
sandbox or invalid reply leaves the turn for operator reconciliation.
The CLI's built-in file-tool protections are best-effort, not an OS sandbox.
Do not treat this as isolation from a hostile host or a malicious executable.

## Remove a host

`docker compose down --volumes` deletes the journal, the worktrees and the
sign-in of that mission. Export the commits and evidence you need first.

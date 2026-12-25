# Operator shift

This procedure is mandatory when control of a Breed mission passes to another
person, agent, provider or session, including recovery after a crash. It also
applies between missions when a successor inherits work. A consultation, code
review or status check alone transfers no control.

Use the [onboarding procedure](agent-onboarding.md) for role readiness. Record both checks in one private shift record.

**One operator may act at a time.** The owner designates the successor. A new
session does not authorize another dispatch. Keep the existing human gates.
This is an operating rule. The pilot's transaction lock protects individual
operations and cannot establish exclusive control for a whole shift.

## 1. Outgoing operator releases control

- Stop issuing commands. Identify any other writers, timers, bridge clients,
  live calls, queued jobs, quota waits and pending claims. Arrange a controlled
  pause with their owners. Do not cancel work or clear a claim merely to transfer.
- Read the persisted status of an existing mission. Record the mission ID,
  revision, phase, exact target or claim, latest human decision and remaining
  authorization. For preparation only, record the absence of a runtime without
  invoking a command that might initialize one.
- Complete the [private shift record](examples/operator-shift.md) with UTC time,
  predecessor and successor, source and runtime pins, workspace state, receipts,
  outstanding actions and the next permitted step. Include the
  [decision and reuse inventory](csa-policy.md#inherited-decisions-and-reuse).
  Link existing evidence instead of copying a transcript.
- Append a release entry and notify the designated successor through the
  authorized private channel. After release the outgoing operator stays passive.
  If a call is still running, allow observation only until it is reconciled.

## 2. Incoming operator reconciles independently

1. Confirm the owner designation, release and mission identity. Read the actual
   runtime and event history, current role instructions, policy, verification
   contract, driver and input hashes. Verify the installed runner separately
   from the development checkout. Do not infer either from a branch name.
2. Compare each pinned commit, remote head, local worktree, dirty files, branch
   ancestry and candidate evidence. Distinguish an unrelated dirty checkout
   from a mismatch in an active input. Preserve both. Never silently update a
   pin, replace a role file, reset, clean, switch main or reuse a stale receipt.
3. Reconcile calls, side effects, receipt IDs, costs and resource limits. Check
   the existing dispatch before spending another call. For a live, uncertain,
   lost or conflicting claim, follow [runner recovery](runner.md) and stop
   before retry. A missing result is not proof that no effect occurred.
4. Distinguish approved decisions, existing implementations, open choices and
   required changes. Confirm what is out of scope, deferred or expired. A prior
   approval remains evidence only for its recorded mission, revision and scope.
   Never transfer an exception to a new target or candidate by implication.
5. Immediately before taking control, read back the state again. If it changed,
   repeat reconciliation. Record the observed revision and target, discrepancies,
   and either **accepted** or **blocked** with a reason. Notify the owner. Only
   after acceptance may the successor act within existing authority. A pending
   human gate stays pending. Use a fresh event ID for each new human command.
   Do not reuse the gate target as the command identity.

## 3. Branch and worktree transfer

Owner designation for the recorded scope authorizes the incoming operator to
take over the named branch **and the same existing worktree** after acceptance.
No second checkout or separate permission is needed for that transfer. Continue
in place, including in an explicitly assigned dirty worktree. The current gate,
role restrictions and approved operations still govern what may be changed.
An INITIAL_GATE permits no implementation. A detached reviewer checkout remains
read-only and independent. Unassigned checkouts and unrelated changes remain
outside the transfer.

- The outgoing operator identifies repository, worktree path, owning role,
  branch or detached state, HEAD, upstream and its last verified SHA. Use
  `git worktree list --porcelain` and `git -C "$WT" status --porcelain=v2 --branch`.
  Record staged, unstaged, untracked, ignored local dependencies and any open
  conflicts or operations. Identify mission-owned work separately from other
  edits. Preserve private recovery evidence for unfinished work.
- Record digests of the staged and unstaged binary diffs and an inventory of
  relevant untracked files with content digests where safe. Never copy secrets.
  The incoming operator independently compares the inventory, index and working
  files before acceptance and again before writing. A matching HEAD alone cannot
  prove equality. Stop on unexplained differences or unclear ownership.
- Coordinate the end of old write access including editor or automation writes.
  The successor uses the recorded path and respects existing branch occupancy.
  Never force checkout, unlock, prune, clean or drop worktrees to gain access.
  If a different host cannot access the path, arrange an authorized secure
  transfer and verify the reconstructed state before resuming. A remote branch
  alone does not carry uncommitted work. Respect OS permissions and project
  boundaries. Branch takeover grants no extra push, merge or release rights.

## 4. Exceptions and audit

If the predecessor is unavailable, the owner must explicitly designate recovery
and establish that old writers are inactive. Record the missing release and the
owner decision. A second writer, unexplained drift, missing required evidence,
ambiguous authority or unresolved effect blocks further action. Report the exact
discrepancy and the smallest decision needed. Continue only read-only investigation
until resolved. Never fabricate an acknowledgement or edit the kernel journal.

Keep records append-only in private mission evidence, one file per shift.
Reference corrections by ID. Report operator effort separately on each side of
the boundary. Count each provider request once across both records, even if a
retry reuses earlier evidence. Preserve failed attempts and mark missing usage
unknown. Follow [usage accounting](usage-accounting.md). Keep secrets, private
paths, raw receipts and personal information out of public commits.

## Acceptance examples

| Observation | Required response |
| --- | --- |
| New operator sees the same INITIAL_GATE and an applied reviewer receipt | Acknowledge the gate. Present the existing plan. No new reviewer call or approval. |
| Reviewer workspace matches the pin but a separate main is dirty | Record the distinction. Leave main untouched. |
| Runtime has advanced since release or another operator is active | Block writes and reconcile again. |
| Previous agent timed out with an uncertain claim | Inspect effects and retain its receipt. No automatic retry. |
| Successor mission is prepared without runtime | Verify files only. Wait for explicit start authority. |

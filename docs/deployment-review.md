# Reviewing a Breed deployment before the first turn

Use this checklist with the [portable execution contract](portable-execution.md)
and [Pilot configuration](bees-n-drones-mcp.md#run-the-two-local-roles).
Record one decision per deployment and phase. A reference VM establishes
what worked in that fixture. To rely on it elsewhere, compare the effective
bindings and repeat the measurements in the intended environment.

## Inspect without dispatch

1. Read `breed_status`. Record project, mission, revision, phase, next action
   and any outstanding claim or quota wait reported. Identify the serving
   instance and authoritative state store. Treat equal names on different
   engines as independent until continuity is demonstrated.
2. Compare the project declaration, generated mission settings and mounted
   bytes. Confirm the verification contract, review requirement and trusted
   authority settings. Read only the required fields. Keep account details,
   private keys, provider data, host paths and journal contents out of the report.
3. Compare the exact project commit on the source machine with the intended
   distribution source. Inspect the worktree and branch inventory. Confirm
   that a clean deployment can fetch or import the approved objects. A moving
   branch or current local checkout alone cannot identify the baseline.
4. Inventory the actual status service, Pilot, verifier and tools separately.
   Record artifact digests, including libraries behind launcher scripts.
   Compare the effective deployment definition with the running bindings.
   Distinguish an installed image, a running process and a tested configuration.
5. Inspect the configuration parser without invoking the Pilot entry point.
   Check the eight execution settings, both instruction files, model selection,
   trusted key assignments and phase policy. Resolve paths in the target
   environment. Verify disjoint roots, mount permissions and tool provenance.
   Do not assume a host directory is the worker's checkout.
6. Compare the evidence below. Record the observed fact, missing evidence,
   owner and next test. Keep dispatch blocked on a mismatch or unresolved
   prerequisite. Record status again after the inspection.

## Evidence to collect

| Owner | Question | Evidence for the intended phase |
| --- | --- | --- |
| Project | What is authorized? | Exact project and mission, source revision, role, task scope, model, instruction digests, write policy, verification contract and separate human decision. |
| Operator | Which store is authoritative? | Same mission identity and state across status, Pilot and restart. Demonstrate lock, atomic replacement, replay and pending-claim handling on disposable state. For a transfer, specify the single writer, cutover, rollback and reconciliation procedure. |
| Adapter maintainer | Does the launcher actually work? | Rebuildable artifacts and a fresh [offline preflight](portable-execution.md#optional-linux-failure-handling-verifier) for the target identity, launcher, filesystem layout and phase. Include the deployment digest, effective fingerprint, tool pins, exit code and all checks. |
| Operator | Are the real boundaries represented? | Substitute synthetic resources at the intended mounts. Verify access from parent, child and peer, aliases, inherited handles, protection of other missions, private temporary storage and cleanup. |
| Adapter maintainer | Can the trusted client reach only authorized services? | Declare caller, endpoint and operation. Test the authorized client and quota path against a local double, and denial for role commands and children. Include relevant sockets and protocols. Keep real credentials out of the trial. |
| Operator | Can effects be contained? | Enforced resource bounds, observed timeout and cancellation, descendant termination or quarantine and a process for reconciling uncertain claims before retry. |
| Project | Who may approve or verify? | For the signed Pilot, independently provision distinct public keys in trusted mission settings. Exercise the exact import boundary with test keys. Specify who validates the candidate, environment and artifacts. Keep other operator commands private. |
| Operator | How is stale evidence rejected? | Bind the decision to the candidate artifacts, settings, phase and current status. Check before creating a claim. Exercise wrong, missing and stale evidence with zero starts and unchanged synthetic state. Repeat on an independent clean deployment. |

## Record the decision

Use a fresh record per attempt. Link evidence by digest or reviewed artifact
reference. Store local deployment details separately. A short reusable record
can use the following fields.

| Field | Entry |
| --- | --- |
| Scope | Date, project, mission, revision, phase and intended permissions |
| Inputs | Candidate revision, tool and distribution digests, authority and policy references |
| State | Serving instance, store identity reference and recovery evidence |
| Measurements | Deployment and effective fingerprints, report reference, exit and independent reproduction |
| Differences | Confirmed mismatches, untested paths and evidence needed for each |
| Decision | Blocked or ready for operator review, owner and smallest next test |
| End state | Status after inspection and any changes made |

The existing Pilot commits a claim before invoking its environment.
`run-read-only` can dispatch real work and proceed to a gate. Keep it
out of inspection procedures. An offline pass never supplies permission
to start a role. See the [SMA-475 assessment](experiments/sma-475-deployment-review.md)
for a completed example.

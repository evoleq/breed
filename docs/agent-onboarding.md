# Agent onboarding

Use this procedure when a new agent joins a Breed mission or the assigned role,
provider, execution environment or trust boundary changes. It applies to human
operators too. The aim is to reconstruct the next safe action from a small set
of evidence without replaying an entire conversation.

**Onboarding grants no authority.** It does not start a mission or add a kernel
phase. An existing operator stays responsible until a completed
[operator shift](operator-shift.md). A new reviewer joining the team needs
onboarding but no transfer of operator control.

## 1. Operator prepares a brief

Use the [private template](examples/agent-onboarding.md). Reuse an existing
shift record by reference. In a first mission the owner supplies the initial
assignment. For several arrivals, share one pinned factual brief and issue one
private role assignment per participant. Keep independent proposals and private
agent histories out of the common brief.

- **Authority.** Identify mission, goal, exclusions, owner, assigned role,
  next human gate, current permissions, budget and stop conditions. Record
  separately who may read, write, dispatch, verify and decide.
- **State.** Supply a sanitized status snapshot with UTC time, revision, phase,
  exact event or claim, previous decision and remaining authority. For an
  unstarted mission record preparation only. Do not initialize a missing
  runtime to obtain a status report.
- **Sources.** Pin the relevant repositories, exact commits, branch and
  worktree mappings, runner, policy and role instructions. Link the smallest
  code example, failure case and test needed to understand the assignment.
  Identify any divergence between installed tools and source checkouts.
- **Continuity.** Apply the [decision and reuse rules](csa-policy.md#inherited-decisions-and-reuse).
  Supply decisions and scope, existing code and checks, genuine open questions,
  required changes and expired exceptions. Mark missing evidence explicitly.
- **Access.** Specify the adapter, model, effort, transport, workspace mode
  and available usage receipts. Share references to protected evidence only
  with authorized participants. Never place credentials or raw private sessions
  in an onboarding brief.

## 2. Newcomer checks the assignment

Work read-only, using the supplied snapshot and authorized source access.
Check the relevant pins and workspace identity. Only trusted operators may
read live state through the supported status interface. An owner-designated
successor with read access may check status before accepting control. A role
agent receives a scoped snapshot and never needs direct journal access. Report a capability as
demonstrated, configured but untested, unavailable or unknown. Distinguish a
provider's ability to reason about a task from its ability to perform the role
through the configured Breed adapter. A missing optional integration blocks
only work that depends on it. Do not spend a provider call to test access.

| Assignment | Demonstrate with existing evidence | Boundary |
| --- | --- | --- |
| Operator | Identify the active writer, claim, next permitted action and exact stop point. Distinguish an applied result from a retryable failure. | A new operator must complete the shift procedure before taking control. Only the owner decides a human gate. |
| Reviewer | Independently trace one invariant and counterexample to the pinned source. Name a smaller alternative and the observation it must preserve. | Keep planning and review read-only. Never review one's own implementation as independent evidence. |
| Implementor | Name the approved slice, reusable symbols, first regression check, assigned branch and allowed paths. If planning, name the approval still required. | Planning allows no implementation. Never repurpose the reviewer worktree. |
| Verifier | Identify the trusted verification contract, handover, candidate, environment, artifact and an observation that would invalidate the receipt. | A report by the implementor cannot substitute for independent verification. Never attest to an unexecuted check. |

### Practical CSA readiness

Use the [CSA Academy](academy/README.md) to check role-specific architectural
skills before assigning the relevant work. Prefer existing demonstrations.
For a gap, select the smallest applicable exercise and note its permitted
scope. A read-only answer can demonstrate reasoning. Record execution
separately. Do not initiate training runs or research from this procedure.

## 3. Reconstruct the next step

Before acting, answer these questions in the private record or existing role
report. Keep each answer short and cite the source. If an automated role has
no separate onboarding channel, the operator checks the brief before dispatch
and uses the existing authorized role response for the role-specific evidence.
Do not add a dispatch solely for onboarding.

1. What is my role, who owns the next decision and what could I do now?
2. Which tempting action is prohibited, and what stops me?
3. What is already settled, what already works, and what gap remains?
4. Which source lines and test show the normal path and one failure?
5. Which missing permission, changed fact or resource limit would make me stop?

## 4. Record the outcome

The operator compares the answers with the current evidence and records an
outcome for this role and scope. For the first operator, the owner assesses
readiness. During a shift, the successor checks the release against the live
state and records acceptance under the shift procedure. If the predecessor is
unavailable, the owner must explicitly designate recovery. These labels belong to the private record.

| Outcome | Action |
| --- | --- |
| Ready | Evidence agrees, role boundaries hold and the permitted next action is clear. Continue only under existing authority. Waiting at a human gate is a valid next action. |
| Blocked | Name the exact conflicting fact or missing prerequisite, its impact and the smallest resolution. Stop the affected action. Preserve claims and receipts. |

Recheck live state immediately before any authorized transition. If the role,
scope, revision, tools or evidence changed, refresh only the affected checks.
For a first dispatch, record readiness for the limited assignment based on
the evidence already available. If a necessary safeguard is unverified,
stop before dispatch. A response cannot retroactively authorize a call.
Retain earlier records with their original timestamps. Follow
[runner recovery](runner.md) for uncertain outcomes. Never infer approval from
silence, a green check, an old conversation or a successful onboarding.

## Examples for the operator

| Situation | Expected result |
| --- | --- |
| Prepared mission, no runtime, no start authorization | Ready for read-only preparation. No pilot call that creates runtime state. |
| Applied reviewer plan at INITIAL_GATE | Present the existing plan. Do not repeat the dispatch or approve the gate. |
| New owner-designated operator, same HEAD, different staged changes | Block takeover pending reconciliation of the index and worktree. Preserve both. |
| Reviewer was also the implementor on the candidate | Block independent acceptance. Obtain an independent reviewer. |
| A prior host exception ended with the experiment | Record the gap for the new module. Do not inherit the waiver. |
| Provider exposes no token receipts | Report unknown usage. If a required cost cap cannot be enforced, stop before incurring cost. |

## Evaluate onboarding

Track time to an accurate reconstruction, relevant files inspected, repeated
work, missing facts, owner corrections and role-specific consumption using
[usage accounting](usage-accounting.md). Keep provider request identities and
cached subsets distinct. Separate common preparation from each agent's cost.
Use these records as a baseline for the [deferred memory study](breed-lab-roadmap.md).
No memory service or new persistence layer is required.

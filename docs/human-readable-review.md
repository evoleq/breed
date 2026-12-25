# Human-readable review evidence

A green verification pipeline is necessary under a contract that requires it, but it does not by itself establish that humans can understand or maintain the implementation. Human comprehension is a first-class quality criterion, not a cosmetic preference.

## Required at implementation handover and independent review

The implementing agent presents a concise, source-grounded code walkthrough to the reviewer and human owner. The reviewer independently inspects the actual candidate and presents its own findings, not simply the implementor's selection or verdict. Before final human approval, the owner sees the reviewed implementation and relevant unresolved tradeoffs.

Each report includes:

1. Candidate commit, relevant source paths, symbols and exact line ranges. Quote actual code from that candidate, not an idealized rewrite or pseudocode. Mark omissions and provide enough surrounding context to avoid hiding complexity.
2. One representative high-level composition or workflow showing the intended domain operation.
3. Its local steps/types and the relevant boundary or adapter, showing where technical mechanics and effects are placed. Explain how the implementation preserves prerequisites, input/output context, state and authorization where relevant.
4. One representative test scenario and the corresponding actual verification result. Explain what it establishes and what remains unverified.
5. Remaining noise, exceptions to the project's architectural conventions, or unnecessary abstraction. Show counterexamples or changed code that is difficult to read, not only favorable snippets. Where helpful, show exact before/after excerpts with their respective commits.
6. Trace inherited decisions to their authority and scope. Show which existing code moved, changed or remained as evidence. Verify preserved behavior against the predecessor and challenge duplicate implementations, unjustified replacement or expired exceptions.

Keep the main walkthrough short (normally three to five focused excerpts, not a fixed quota). Provide source links and offer further detail rather than dumping a large diff. Use the project's private authorized channel; never publish credentials, private code, personal data or raw model output to a public log.

## CSA review questions

Apply the [mandatory CSA policy](csa-policy.md) to the exact candidate. Use the questions below to examine its claims, including the reasoning scope for a specific reader and task.

- Can the human recognize the business intention and the sequence of operations from the top-level code?
- Are local contracts and composition explicit? Are the right details exposed rather than hidden by naming or an elaborate DSL?
- Does the domain layer avoid incidental context plumbing, repeated error handling, transport and resource-management noise? Are these mechanics still inspectable at their appropriate boundaries?
- Are existing project abstractions reused where suitable, rather than inventing a parallel framework?
- Are data and execution context distinguished, and are effects, failure paths and dependencies still evident?
- Do the tests read as meaningful scenarios, with prerequisites, observations and failure behavior visible?

Noise reduction is not line-count minimization. A longer explicit local contract may improve comprehension. A fluent expression that conceals authorization or incorrect state propagation is not evidence of architectural quality.

## Human approval

Present `[CODE_REVIEW]` as a distinct section before the final `[APPROVAL_REQUIRED]` decision. The owner can ask for more context or request corrections. The reviewer must not interpret silence, a green CI result or an attractive excerpt as human approval. A changed candidate requires new relevant evidence; no stale excerpt may stand for the changed code.

Enable `requireCodeReview` on the mission's verification contract and wire the agent through `managedWorktree`. Implementor and reviewer select categorized source ranges, and Breed reads the text from regular files in the exact candidate commit. The journal stores the excerpts and `RunOutput.codeReview` exposes the current handover and review evidence before the approval prompt, including after a restart. Complete coverage requires workflow, local contract, boundary, test and tradeoff categories. The human evaluates the selected excerpts and what they establish.

The test-readability criterion is motivated by CSA Chapter 7, Tests as Readable Workflows: the scenario exposes its business trajectory, the local adapter contains interaction mechanics, and the report distinguishes intended behavior from what was actually established. This document describes the review requirements in general terms and does not publish private manuscript content.

# First self-hosted Breed trial — proposed protocol

Status: planned, not executed. Breed will be used to develop Breed on one small, bounded task once model adapters, execution isolation, verification coupling and human review evidence are ready.

## Goal

Evaluate whether project-owned agent cooperation reduces incidental coordination effort while preserving the human's ability to understand and control the code. A technically correct result is not sufficient if its architecture becomes opaque.

## Collect during the trial

- Candidate and base commits, exact plan approval, questions, decisions, handoffs, independent review and verification receipts.
- Time spent by the human, clarification requests, unsolicited questions and messages, and where manual intervention was needed. Distinguish model time from human time.
- Code walkthroughs at implementation and independent review, with exact source excerpts and references. Preserve unfavorable findings and any requests for more context or correction.
- Per-request usage receipts, known token/credit subtotals by role/provider/model and completeness; include failed or revoked dispatches and distinguish unknown cost from zero.
- Actual changed code, test evidence, workspace inventory and remaining architectural exceptions. Record whether each claim is observed or inferred.

## Human interview after the experiment

Use the actual reviewed excerpts and full source when needed. Ask open questions first, before optional ratings, so the interview does not lead the participant.

1. What does the implementation do? Can you trace its main workflow from the shown source without the agent's explanation?
2. Which parts are particularly easy or difficult to understand, and why? Where did you need more context?
3. Where has incidental technical noise been reduced? Where has noise merely been relocated or concealed by abstraction?
4. Are the boundaries, local contracts, state transitions and effects clear enough for you to modify the code yourself?
5. Do the tests convey the intended behavior and the relevant failure cases? What does the green CI actually establish?
6. Were code excerpts representative of the implementation, or did the agent show only attractive parts? Were exact source references useful?
7. How well did the questions, explicit messages and approval requests support your decisions? When did you still need to ask what was happening?
8. Could you accept responsibility for maintaining the result? What would you change before approving it?
9. Compared with your prior workflow, which parts reduced or increased your effort? What should be improved in Breed?
10. Did visible consumption per request and ticket help you make decisions about delegation, review depth, or model selection? Where was usage unavailable or unnecessarily high?

Optional self-reported ratings (1–5, anchored at 1 = very poor, 5 = very good): workflow comprehensibility; local code comprehensibility; architectural transparency; test readability; decision confidence; communication clarity. Preserve explanations and counterexamples; do not aggregate into an unvalidated single CSA score.

Record actual human responses separately from agent observations and hypotheses. One trial and one participant cannot establish a general causal effect. No interview response or success claim should be invented in advance.

# Connection cue comparison · operator run sheet

This is an uncommitted test-gallery slice, stopping before owner Gate 1 acceptance.
No production sources, graph schema, dependency, import/publication policy or layout format changed.

## Checks (operator only)

Test files were completed before support-code edits. No compilation or tests were run by the implementor.
The characterization is `characterizationLabelClickStillResolvesToOwningEdge`; it has no observed green receipt.
New-contract tests initially referenced absent symbols; there is no observed red receipt.
Run with installed dependencies only; stop on resolution, display, isolation or input failure:

```sh
./gradlew --offline :breed-lab:test --tests 'org.evoleq.breed.lab.ui.*'
```

Retain actual results separately from intended assertions. No parent CI result verifies this candidate.

## Gate 1 host

Requires the existing bundled JBR/Skiko host, a focused display, and an empty, canonical direct child
of the JVM's real temporary directory named `breed-ui004-host-*`. The example assumes that directory
is `/tmp`; adapt only to the actual JVM temporary directory. The guard remains unchanged and rejects
existing material, symlinks, other layout paths and user-state fallback. Fixture setup is one CREATE_NEW
write before mounting; it is separate from the observed connection layout command count.

Run once per width/theme: 500/light, 500/dark, 1320/light, 1320/dark. Use a fresh directory each time.
Unset `BREED_GRAPH_HOST_WIDTH_DP` for 1320; an explicit value of 1320 is intentionally rejected by the
inherited width guard. Set theme to `dark` for dark runs. Use `unattended` in place of `guided` for the
same inputs/assertions with shorter viewing pauses. A virtual display must provide focus for unattended runs.

```sh
connection_proof_dir="$(mktemp -d /tmp/breed-ui004-host-XXXXXXXX)"
env -u BREED_ASSIGNMENT_ROUTE -u BREED_ASSIGNMENT_CASE -u BREED_ASSIGNMENT_MANUAL \
  -u BREED_ASSIGNMENT_PACING_MS \
  BREED_GRAPH_DESIGN=1 BREED_CONNECTION_MODE=guided \
  BREED_GRAPH_HOST_PROOF_DIR="$connection_proof_dir" \
  BREED_GRAPH_LAYOUT_PATH="$connection_proof_dir/layout.json" \
  BREED_GRAPH_HOST_WIDTH_DP=500 BREED_GRAPH_THEME=light \
  ./gradlew --offline :breed-lab:runMissionPreview --args='--graph-host-proof'
rmdir "$connection_proof_dir"
```

For 1320, add `-u BREED_GRAPH_HOST_WIDTH_DP` to `env` and remove its 500 assignment.
Do not recursively remove the directory: modified fixture content is preserved by the host, and rmdir
will then fail safely. Close the guided window after comparison. Unattended mode closes on PASS.

The shared trajectory is Reviewer → Services & MCPs using the FREE assignment fixture, with the owner
remaining free: ready → real right press → interpolated right drag crossing slop → hover pause → release
(or real Escape followed by release) → assert → result pause → actual Reset click. Repeat outline success,
outline cancellation, marker success, marker cancellation. Each condition has a 15-second deadline;
viewing pauses are separate (guided 3000 ms, unattended 350 ms). The discreet cursor is drawn from the
positions actually dispatched, never from an alternate animation. No global pointer or Robot is used.

PASS requires the expected scoped directed draft on successful release, no addition on cancellation,
no active preview, no graph click/menu/navigation, unchanged accepted positions/membership/group bounds,
zero layout command attempts, identical fixture bytes, no layout lock and successful Reset after each case.
`CONNECTION PASS gate=1 ... writes=0` is workflow evidence only after the operator observes it.
The visible status exposes cue, draft count and command attempts; accessible descriptions expose source,
destination, directed draft type and preview/accepted status. Operator must inspect actual accessible names,
focus, clipping and contrast. A screenshot cannot prove state separation or lack of effects.

## Code-reading route and limits

Read `GraphInteraction.kt` raw hits/menu ownership → `GraphGestureAdapter.kt` press/slop/final sample →
`GraphDesignPreview.kt` opt-in admission/move/release → `GraphConnection.kt` pure eligibility and atomic
command-free transition → `GraphConnectionWorkflow.kt` real-input driver and observations.

The normal path captures the source on press, admits after slop, delivers movement before release,
revalidates the final live hit and consumes one gesture with one draft and no commands. The exceptional
path rejects a removed group or top label/edge, clears only the matching preview and preserves drafts.
Tests specify both paths and late callback identity; runtime callback ordering has not been measured.
ToolKit 0.8.0 command-free Flow/Evolution follows GraphAreaSelection.kt; no new Store/framework is added.
The linear draft scan and extra host geometry remain reader/runtime costs; no reduced-effort claim is made.

Four endpoint combinations are specified in pure tests. Gate 1 drives only Reviewer → SERVICES, using
one existing synthetic fixture. A second non-mission live fixture, four live outcomes, parallel observed
handoff comparison, explicit Reload control/check, broad interaction regression execution, latency,
accessibility inspection and independent review remain unverified or outside this first visual slice.
Session teardown clears remembered state; Reset is exercised; explicit Reload is not implemented here.
No owner cue decision, Gate 2 approval, acceptance, commit or delivery is implied.

Owner comparison after all four width/theme runs: which cue makes the group destination unmistakable,
outline or marker, including the cancelled drag?

## Desktop coordinate correction (operator verification pending)

The connection driver now converts Compose physical content pixels to AWT logical window units,
using the live content-pane origin and device transform for both drag and Reset. The focused
`desktopPointerConvertsPhysicalContentPixelsBeforeAddingDecoratedOrigin` test was added first;
it covers undecorated, decorated and 2x coordinates. It has not been executed by the implementor.
Readiness requires measured/expected geometry agreement and 600 ms of stable endpoint/viewport
bounds with graph and window focus before pressing. Failures report actual/expected endpoints,
measured and expected geometry, focus owner, content origin and device transform.
German guidance introduces A/B, success then Escape, and announces Reset between scenes.
The decorated-desktop diagnosis and correction still require the operator's real-host validation.
No build, test execution, git write, network, external input, private-log access or delegation was
performed for this correction. [USAGE] Implementor request coverage, provider/model receipts,
tokens, cost and operator effort are unknown. No private evidence was created.

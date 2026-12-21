# Breed Lab — first development mission

Status: bootstrap and proposed acceptance contract; not an executed experiment or approved reviewer plan.

Mission: breed-lab-idea-001
Issue: https://github.com/evoleq/breed/issues/14
Implementation branch: feature/breed-lab-idea-mvp
Initial product baseline: fb31cc82d8ae40fb21083e909b3a2de711a2b2bf
Baseline verification: https://github.com/evoleq/breed/actions/runs/50497397783

## Goal

Deliver the smallest usable Breed Lab for IntelliJ IDEA vertical slice. A user opens a Tool Window, sees a synthetic mission projected from the real Breed cooperation model, makes one admissible human decision and observes the confirmed transition and history. No authenticated model calls are required for the demo. The development mission itself should use Breed with independent reviewer and implementor roles and explicit human plan/acceptance gates.

Use Kotlin, Compose Desktop and Evoleq ToolKit according to Compositional Software Architecture: immutable domain state, pure projection and typed commands, explicit effect boundaries, local composition and readable tests as living documentation. Keep the shared UI independent of the IDEA host; a minimal standalone test host is useful only if it does not delay the IDE slice. No alternative orchestration engine. The public community implementation stays in this repository.

## First reviewer task (read-only)

Inspect the exact starting checkout, the current Breed state/command APIs, runtime boundaries, existing Gradle/CI/release setup and Evoleq ToolKit's actually resolvable artifacts. Report source-grounded findings, assumptions and unresolved issues. Produce a small implementation plan for human approval before implementation. In particular:

1. Select a compatible IDEA target, IntelliJ Platform Gradle Plugin, Compose/Jewel versions and JDK/Gradle toolchain, with evidence of a compatible combination. Do not silently change the existing Breed toolchain. Isolate the Lab build if required; justify the dependency boundary and keep root verification meaningful.
2. Select the smallest justified Evoleq ToolKit abstractions and pin exact versions or reviewed commits. Confirm independent resolution in CI, not a local-only composite checkout. Verify license and redistribution rights for ToolKit and other dependencies before public distribution. Do not infer a license from artifact availability.
3. Identify how the pure graph/state projection and one typed, revision-bound human command can use the actual Breed kernel. The UI must not own an alternative transition model or write journals directly. Document how a synthetic fixture differs from a live mission.
4. Specify tests first: valid decision, stale/invalid/unauthorized decision, history reconstruction, observed vs possible transitions, and one host-level smoke for Tool Window startup and interaction. Prefer deterministic fixtures; no real provider calls, hidden waits or credentials.
5. Define incremental CI and distribution changes according to the gates below. Check existing release branches, not just main, before reusing publication machinery.
6. Describe a minimal Compose host integration and the independent review evidence to be collected. No complex graph editor, commercial infrastructure, broad monitoring, or multi-mission orchestration in this slice.

## Implementor task (after explicit plan approval)

Implement the approved slice in small test-driven commits. Write behavior-oriented tests and verify their failure before implementation where practical; record exceptions rather than inventing evidence. Use the existing abstractions where appropriate, keep UI and effects at the boundary, and keep the high-level workflow readable. Update executable examples, test scenarios and a concise architecture/usage document tied to exact source and build results. No public release, automatic merge, provider calls for the synthetic demo or unrelated refactoring. Submit exact candidate SHA, test/CI/package evidence, source excerpts and remaining tradeoffs for independent review.

## CI and distribution acceptance contract

* Preserve existing Kotlin and Lean checks. Extend PR/push verification for Lab modules with pinned toolchains and independently resolved dependencies, headless deterministic tests, IDE plugin build, plugin structure/compatibility verification and a host smoke on an appropriate runner. Clearly distinguish tests that are headless from an actual IDE launch. Report any missing checks as such.
* Create the installable IDEA ZIP on CI and retain it with version and commit provenance; verify archive contents and declared IDE compatibility. A local install from the artifact is the first delivery path; do not make a Marketplace account a prerequisite for trying the MVP.
* Reuse the repository's existing release conventions and credentials only where applicable. Existing Gradle Plugin Portal / Maven Central releases are not IDEA Marketplace releases. Keep release-only credentials out of PR jobs. Plan versioning and immutable artifacts, checksums, exact-SHA green verification, repeat-safe release logic and a separate explicitly authorized Marketplace publication gate; identify required plugin ID/account/token/signing setup rather than assume it. No credentialed publication from an arbitrary feature branch. Signing and remote readback must be verified before claiming those release stages are done.
* Publish reusable library modules only if a real consumer needs them; verify chosen coordinates, transitive metadata, licensing and an independent consumer. Do not publish private runtime state, credentials or raw agent logs.

## Experiment protocol (exploratory)

Record the actual baseline (including this bootstrap commit), runtime release/commit, model and configuration, permission/verification contracts and acceptance tests before the first role dispatch. Use a new isolated mission and managed worktrees, not an existing pilot's state. Run the required synthetic execution/preflight checks on the actual host; stop on a blocker, do not relax isolation. Review plan, then implement, independently review exact candidate and ask the human to accept.

Record observable elapsed/active time separately, human interventions by category, feedback and retry loops, waiting and blocked states, usage coverage, changed files/modules, dependency edges and test results. Preserve evidence provenance and negative findings; unknown values are not zero. The first experiment is descriptive, not a controlled causal comparison. A second host-reuse experiment can test how much code is actually reused. Do not publish private evidence.

## Bootstrap status

This document is the human/ChatGPT mission brief, not output from a Breed reviewer. No role has been dispatched by creating it. The main baseline has verified CI; release-specific publication workflows have succeeded, but Lab-specific CI, distribution and IDEA compatibility are not yet established. Record the actual mission preflight, reviewer plan, human approval and implementation evidence separately.

## Verify the installed plugin and synthetic graph

Use IDEA Ultimate 2026.3.0.1 (build 263.7307.353), JDK 21 and Gradle 8.14.3.
Run the commands in [Verify Breed Lab](../../.github/workflows/verify-lab.yml)
from the candidate checkout. The workflow builds and verifies the plugin,
records the ZIP checksum, and runs the installed smoke under Xvfb and Openbox.
Record checkout SHA, workflow run and attempt, and ZIP checksum. Record Kotlin
`gradle check` and Lean `lake build` (from `formalization-lean`) separately
for the same SHA. Lab run 50794732097 belongs to the pinned baseline.

For visual checks, verify the ZIP against `SHA256SUMS`, install it from disk
in a fresh IDEA profile and open a disposable project. Open **Breed Lab →
Synthetic Demo**. At revision 1 select Reviewer, then select the observed plan
proposal and the possible responsibility transfer by their status labels.
Check the plan and target in the inspector and the proposal event details.
Verify **Approve demo plan** stays visible and disabled while inspecting nodes
and edges. Select **Human interaction** to enable it.
Zoom with + and −, drag the graph, and use Fit to restore its framing.
Repeat the inspection at a narrow Tool Window width with light and dark IDE
themes. Capture the graph before approval. With **Human interaction** selected,
check its role and target in the inspector. Click **Approve demo plan** and
verify revision 2, the observed transfer, the next responsibility on
Implementor and the absence of the approval control. Select the transfer to
inspect the accepted event and capture the resulting graph. Attach the
screenshots and record each interaction and its result. Use synthetic data
for the graph and the existing disposable fixture for the local Mission smoke.

### Implementation checks

The initial Gradle test attempt stopped before compilation because the
sandbox blocked the Gradle daemon socket. The available system Gradle was
8.10.2. A direct Kotlin 2.3.20 compilation of `DemoGraphTest` against the
kernel and fixture without the projector failed on unresolved `projectDemo`.
With the projector included, JUnit 4.13.2 ran the two graph and three fixture
tests successfully. The Compose panel also compiled directly against the
cached Ultimate libraries with the Kotlin Compose compiler and JVM target 21.
The Gradle, installed ZIP and visual checks above require a separate run.

### Follow-up on Lab run 50812074024, attempt 1

The installed smoke reached the persisted approval and selected the synthetic
proposal. IDE notifications covered the inspector and truncated the event and
target in OCR. The smoke now disables notification balloons in its temporary
profile. It saves the original client capture and reads separate, enlarged
crops for the tab header, graph and inspector. Click coordinates are converted
back to the focused client window. The graph places edge labels to the right
of the arrow with a fixed gap.

To isolate OCR from IDE startup, run the smoke's `demo_words` function on saved
client PNGs, then use `agreement_point` on its TSV. With Tesseract 5.3.4, the
prior CI tab and initial graph captures produced unique tab and proposal
matches. A clean local proposal screenshot produced exact inspector matches
for `Connection: Plan proposal`, `Event: reviewer-plan` and
`Target: reviewer-plan`. The covered CI screenshot still failed the exact
target match. Shell syntax and whitespace checks passed. Repeat the installed
smoke to verify notification suppression on the pinned Ultimate build and
repeat the narrow light/dark checks to verify the new spacing.

### Follow-up on Lab run 50808626943, attempt 1

The installed smoke reached the persisted Mission approval at revision 2.
It stopped before opening the synthetic graph because the tab OCR included a
leading curly quote. The follow-up bounds tab recognition to the Lab header,
requires a unique match, and checks focused-window selection, the inspector
and the transition before recording each interaction group in the trace.

With the new renderer-data test and the previous panel source, direct Kotlin
compilation failed on the missing `demoNodes` entry point. With the new panel
and the cached Ultimate libraries, direct Kotlin/Compose compilation and all
six graph and fixture JUnit tests passed. The renderer-data test checks the
labels, placements and parent data consumed by the Compose panel. Installed
painting, inspector interactions, zoom, drag, Fit and the narrow theme views
require the separate GUI run and visual checks above.

### Historical Community fixture instructions

Run the executable fixture scenarios with Gradle 8.14.3 and JDK 21.

```sh
gradle :breed-lab:test
```

The fixture starts at `INITIAL_GATE` after a scripted reviewer proposal. The
kernel evaluates the available approval edge. The approval button submits
the displayed target and revision through the fixture, and replay of the
accepted journal supplies the observed history. Each Tool Window owns an
ephemeral fixture. A live adapter would require authenticated participants
and the transactional `Runner.human` boundary. The projection uses plain Kotlin.

Download the `breed-lab-<commit>` artifact from a successful Verify Breed Lab
run. Check `SHA256SUMS`, then use IDEA **Settings → Plugins → Install Plugin
from Disk** to install the ZIP. Restart, open a project, and select **Breed
Lab** from the Tool Window bar. Confirm `INITIAL_GATE`, click **Approve initial
plan**, and look for `IMPLEMENTOR_PLAN` and **Plan approved** in observed history.

The Linux Community distribution resolved by Gradle for IDEA 2025.1.4 reports
`IC-251.27812.12` in its product metadata. The ZIP compatibility bounds follow
that actual build. The local operator run on commit `80b3513` passed headless
tests, ZIP build and plugin verification with Gradle 8.10.2 and JDK 21. Its
verifier found deprecated, experimental and internal usages in generated
`ToolWindowFactory` default-method bridges. The exact IDE pin and graphical
smoke limit the compatibility claim. Initial failing assertions were not
recorded. PR run 50736818528 passed headless tests, plugin verification and ZIP
inspection with Gradle 8.14.3 and JDK 21. Its checked-out synthetic merge SHA
was `1f14a1fca70b699e4567adaae4eee9b427050e0e` and the branch head was
`1111757c08cd5d8254c3574bca3744603bb81e10`. IDEA logged that it loaded the
custom plugin, then the smoke timed out waiting for the project window.
The installed-ZIP interaction still requires a passing run.

The Lab workflow records the checked-out SHA, Gradle and Java versions, IDE
runtime, bundled UI module inventory, ZIP files and checksum. Its Linux smoke
extracts the same ZIP into a fresh user plugin directory and drives the rendered
IDE under Xvfb and Openbox with mouse/keyboard input and bounded screenshot
checks. It opens a named fixture file so window discovery can match the file
or project title.
To reproduce it, run the workflow's Gradle tasks, ZIP inspection and smoke
commands on Linux with the listed desktop packages. Inspect the screenshots,
window tree, launcher log and IDE log in the evidence artifact if a check times out.

Issue #18 owns a future independent `lab-v…` release. Confirm plugin ID and vendor
ownership, complete the first Marketplace submission and configure protected
Marketplace token and signing credentials. Require a separate human publication
gate, a reviewed SHA with green Lab and relevant core checks, immutable versioned
ZIPs, verified checksums and signatures, repeat-safe release reconciliation and
remote readback. Audit redistribution rights, licenses and notices against the
actual ZIP before distribution. The Lab workflow uses read-only permissions and
requires no publication credentials.

## Issue #16 continuation

Mission 001 ended HALTED after quota exhaustion. The continuation starts at
`761a170b42aa0bac31416ea142e1495cab9a0c1d`. Runs 50737891001 and
50737897696 passed headless verification and ZIP inspection but failed graphical
startup. The latter run's window tree and desktop screenshot show the IntelliJ
IDEA User Agreement displaying the JetBrains Community Edition terms.

On CI, the smoke can accept those terms in the disposable profile created for
that run. The script isolates the IDE home and XDG directories, matches the
agreement window title and class, and looks for the Community Edition heading,
consent label and Continue button in window screenshots. A project that opens
without the agreement proceeds directly to the Tool Window test. For a local
installation, use a clean matching IDEA profile and respond to any agreement
prompt yourself before following the installation example above.

The Lab pins Gradle 8.14.3, JDK 21, Kotlin and its Compose compiler plugin
2.3.20, IntelliJ Platform Gradle Plugin 2.7.1, and IDEA Community 2025.1.4
(`IC-251.27812.12`). The IDEA distribution supplies the Compose and Jewel
runtime modules. The Lab has no ToolKit dependency. The inspected
`release/portal-0.1.0-alpha.4` branch validates and publishes the Gradle plugin
and checks a Portal consumer. The `release/central-0.1.0-alpha.4` branch stages,
signs and verifies a Maven bundle and checks a Central consumer. Issue #18
tracks the independent IDEA publication path.

For the continuation, use a run whose recorded checkout matches the candidate
SHA and record its run attempt and artifact ID. Download the delivery artifact,
verify its `SHA256SUMS`, and repeat the local installation and approval example.
Candidate graphical verification, dependency and ZIP redistribution evidence,
and the downloaded-artifact local installation remain open.

The graph labels are `Observed proposal` and `Possible transfer` at revision 1,
and `Observed proposal` and `Observed transfer` at revision 2. The smoke selects
these labels within the Lab panel and checks the connection name and event details
in separate inspector lines. The renderer regression covers both labels at each
revision. The operator reproduced the earlier mismatch at revision 1 by inspecting
the label rule and its OCR expectation. For this correction, shell syntax and
diff whitespace checks passed in the implementor workspace. Gradle and installed
IDE verification require the operator environment and a fresh candidate SHA.

### Approval control OCR after Lab run 50836349322, attempt 1

The installed smoke reached the selected human gate, where the original OCR
missed the visible approval label. To reproduce using a saved client PNG, set
`evidence` to a scratch directory containing the PNG and load only the
`demo_region`, `demo_words` and `agreement_point` functions from the smoke.
Run `demo_words demo-selected action > action.tsv`, then run
`agreement_point action.tsv '^approve demo plan$'`. For negative captures use
their basename in `demo_words` and add `absent` to the matcher call. The action
crop uses a 65% grayscale threshold before inversion and scaling. The regular
panel OCR supplies the inspector and phase assertions.

With Tesseract 5.3.4, the original TSV failed the exact match in both the CI
and local selected-gate captures. The new action crop returned exactly one
match in each, at client coordinates (954, 129) and (953, 127), respectively.
It found no match in the five preceding captures from each run or in the wide
revision-2 capture. Shell syntax and whitespace checks passed. The full
installed smoke still needs to run on the committed correction.

### Disabled approval OCR after Lab run 50846096779, attempt 1

The 65% action threshold erased the disabled label at revision 1. The
installed smoke uses a single-line crop over the button slot at 15% grayscale
threshold and 300% scale for the disabled label. The enabled label retains
the original action crop. The hint is read from regular panel OCR. Both action
crops must report the label absent after approval.

To replay the image checks, use the saved client PNGs with the functions
described above. Run `demo_words <basename> muted-action > muted.tsv` and
`agreement_point muted.tsv '^approve demo plan$'`. With Tesseract 5.3.4, the
old action crop missed the disabled label in the local and CI captures. The
new crop matched it at (954, 128) locally and (954, 129) in CI. It also matched
the saved proposal selection, possible transfer selection and ineffective
click captures. Both crops rejected the old ZIP capture without the button
and the post-approval capture. The selected-human capture still matched the
enabled label in the original action crop. These are capture replays. The
installed smoke must run again on the committed correction.

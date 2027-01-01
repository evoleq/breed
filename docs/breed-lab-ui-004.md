# Breed Lab UI 004 · Process graph refinement

Mission `breed-lab-ui-004-graph` · Branch `feature/breed-lab-ui-004` · [Issue #37](https://github.com/evoleq/breed/issues/37).
Product baseline 87bc7e02320d8c23915896522c602b87e93e24ae includes accepted UI 003 through PR #36.

## Delivered status · 2027-01-01

UI 004's local editor is delivered in the normal plugin on `2bddb67`, installed
and activated in the owner's IDE. It is not merged into main. See the
[editor guide](local-graph-editor.md) and [current roadmap](breed-lab-roadmap.md#ui-delivery-status--2027-01-01).
Earlier planning text below is retained as history, not a current completion
checklist. Outstanding work, including the unstarted UI 004.g scope, belongs to
[UI 005](breed-lab-ui-005.md) and [UI 006](breed-lab-ui-006.md). Historical kernel
outcomes and accepted evidence gaps remain unchanged.

## Owner intent and fixed foundation

Design the visible process graph. Services are nodes. Other components with a function in Breed may also be represented, including humans, roles, tools, verifiers and gates. Distinguish the process definition, observed execution and historical revision. Preserve authoritative Breed semantics and identities.

The accepted UI 003 components, role-specific labels, semantic colors, subdued completed styling, 12 dp spacing and visible focus are the design foundation. Compose these existing elements around graph selection and inspection. Changes to accepted components require a concrete graph-related need and explicit visual choice. Conversation redesign is superseded, with its history preserved in the scope-correction experiment.

## First slice and visual gates

Reviewer planning inspects DemoPanel, ReplayPanel, DemoGraph, GraphRoutes, ReplayProjection, the shared components and existing tests at exact source lines. Identify reusable renderers, projection contracts, selection/zoom/pan behavior, edge direction and host boundaries.

Propose one small matched Compose comparison on a frozen synthetic process with service nodes, a human gate, reviewer, implementor and verifier. Show current responsibility, completed versus pending work, directed communication and node/edge selection using existing evidenced states. Choose the first variable at INITIAL_GATE, such as node appearance or graph layout. Existing rendering supplies A; B changes one variable. Preserve stable node identities and accessible textual inspection.

INITIAL_GATE selects the first comparison. PLAN_GATE agrees the implementation slice, characterization, invariants, rendering commands, matrix and proposed budget of three visual choices and two technical correction rounds. Human refinement gates choose keep, adopt, adjust or pause. Each accepted frame pins source and fixture hashes. Reopen refinement on material host divergence. Perform isolated IDEA integration after visual acceptance, followed by independent exact-candidate review at FINAL_GATE.

## Acceptance and boundaries

- Services are identifiable nodes; role, available name, responsibility and status are readable without interpreting color alone. Reuse accepted card styling for inspection.
- Directed edges have readable direction and meaning. Selection of a node or edge visibly connects graph and existing inspection/history, without inventing causal links.
- Check normal, selected, focused, completed, pending, blocked and read-only states where available. Characterize zoom, pan, fit, resize and keyboard behavior before changing them.
- Use small/wide manually resized viewports and both themes. Measure actual content geometry and rendered contrast. Preserve critical labels and usable hit areas.
- Projection is deterministic and read-only. Historical prefixes expose only known facts. Do not equate role, agent, service and event identities.
- Freeze synthetic fixtures first, then verify authorized read-only mission 001–004 projections. Keep private journals and captures outside Git and test fixtures outside the plugin ZIP.
- Preserve kernel authority, callback validation and existing effect boundaries. This slice adds no process editor, role management, multi-mission orchestration, runtime lifecycle repair or reply execution.
- Explain actual Evoleq/ToolKit reuse and justified omissions under the [CSA policy](csa-policy.md), supplied Coding Manifest, [review contract](human-readable-review.md) and [usage accounting](usage-accounting.md).

## Research and accounting

Record the misdirected conversation effort as unsuccessful scope alignment, with its private receipts retained. Do not relabel it as graph implementation. Attribute operator coordination and correction separately from role work. Track actual model, level, requests, input/cache/output, known costs and coverage. Unknown remains unknown. Preserve actual characterization and red/green chronology.

For graph work measure source inspection, locality, dependencies, correction cycles, time to stable preview and owner choices. Treat reduced effort as a hypothesis. Carry existing accessibility, OCR, demo lifetime and preview-close observations forward without claiming them resolved.

## Interactive graph backlog from owner refinement

The next requested behavior is dragging an existing group together with its member nodes, plus assigning nodes to a group and detaching them. Named group creation was subsequently authorized through the selection menu; see the creation refinement below. Explicit membership replaces the current prototype's derivation solely from node kind. Proposed initial semantics give each node at most one visual parent group; membership is independent of its role, resource or service type.

Model group translation and membership as immutable layout state. Moving a group changes one transform and preserves child-local positions. Attach/detach preserves the world position through coordinate conversion. A drop emits one atomic layout update for the affected state. Extend JSON with an explicit compatible schema migration that preserves existing saved positions. Test composition, detach/reassign, cancel, edges following members, reload and partial failure. These details are planning proposals awaiting refinement, not completed features.

Additional owner goals for subsequent bounded slices are graph-based configuration editing, resource management, semantic arrangement of nodes/groups/edges, approving work through the graph and human intervention. Preserve existing Breed authority, revision checks and event provenance. Layout editing and mission execution have separately modeled effects.

Operator suggestions to evaluate include undo/redo for layout edits, pinning manual positions before auto-arrangement, focusing incoming/outgoing paths and searching components, clearly displayed live/replay state, and a validated change preview showing configuration differences and affected components before application. These suggestions do not expand the current implementation authorization.

## Architecture planning goal

The owner also wants to use the graph for architectural planning. Support the future design of components, roles, services, resources, groups and relationships, with explicit distinction between a planned definition, observed execution and historical revision. Composition and dependencies should be inspectable, and a planned model should eventually be comparable with actual mission observations. Reuse the established graph vocabulary and CSA principles. Planning edits require an explicit model and validation boundary; a proposed connection must retain its proposed status until authoritative evidence establishes execution. This is a future goal, separate from the current node-detachment refinement.

## Node-detachment refinement checkpoint

The preview can detach a selected node from its visual group while retaining world coordinates and all graph relationships. ToolKit Flow describes a persistence command and tracks its request identity. Successful storage commits free membership; failure retains the original membership and permits retry. The local JSON codec reads version 1 and version 2 and writes explicit membership in version 2. Source/revision-independent layout membership carries no execution authority.

This round implements detachment. Reassignment and moving a whole group remain subsequent refinements. A free node can remain geometrically inside a region spanning other members; its explicit free badge and selected-node label identify actual membership. Current graph routing remains a separate visual follow-up.

## Node action menu refinement

Owner design guideline: component-specific actions belong in a dropdown directly on the component. Each graph node exposes a menu for inspection and detachment; the graph toolbar holds graph-wide operations. Detachment targets the node opening the menu and reuses the existing typed Flow and persistence boundary. An already free node shows its membership rather than offering another detach command. See the shared [UI mission design guideline](interactive-ui-mission.md#contextual-action-design-guideline).

## Direct-interaction refinement

The owner replaced visible node menu triggers with right-click context menus. Primary-button dragging moves nodes, groups together with their current members, or the canvas. A pure hit projection resolves topmost nodes before edge labels/paths, groups and the background. Node rendering order also defines node hit priority. Edge dragging does not modify routes or endpoints in this slice. Secondary-button dragging has no layout effect; temporary area selection remains a later refinement.

Context menus identify their target and offer existing node details/detachment, group framing, connection inspection/framing or whole-canvas framing. Keyboard focus selects a component, Shift+F10 opens its menu, and Enter opens a selected node's details. Popup placement stays within the host window. Escape cancels an active drag and restores its immutable origin snapshot. Group movement preserves membership and member-relative positions, excludes free nodes and emits one atomic batch write at release. Groups with pending detach acknowledgements cannot begin moving. Writes retain the previous failure-reporting policy: an unsuccessful save leaves the provisional visual position and reports that it was not stored.

The preview derives group bounds from explicit membership and member world positions. Group translation uses a shared displacement applied to an immutable origin snapshot; it does not yet introduce nested coordinate transforms or persistent independent group geometry. Overlapping group ownership, creating groups, reassigning members, temporary area selection, undo/redo and graph execution actions remain subsequent design work. Visual acceptance applies to this bounded gesture comparison, not complete mission acceptance or IDE integration.

## Temporary area selection refinement

Secondary-button dragging may begin a temporary selection only on free background, determined at press origin using the existing node/edge/group hit priority. No persistent tool mode is introduced. Crossing the movement threshold starts a normalized world-coordinate rectangle; full containment, including the boundary, highlights nodes and reports their count while dragging. Existing group members can be selected without changing membership. Partial intersections, edge paths and group regions are not selected as nodes. All four drag directions use the same rule.

Releasing a non-degenerate rectangle freezes the selected node IDs and opens its contextual menu at the release position. “Frame area” changes only the camera; “Discard selection”, Escape or dismissing the menu clears the temporary component. Escape while holding the button cancels without a release menu, pan, position change or write. Empty rectangles can have an empty selection and still be framed; zero-area and return-to-origin gestures are discarded. The counter and popup are clamped to the viewport/window respectively.

The selection has a dedicated ToolKit Flow with sealed Inactive, Dragging and Ready states. Its command type is Nothing, constructed through the pinned ToolKit Evolution API with an empty command list. It cannot describe storage or mission execution commands. Direct movement retains the existing graph-position Flow and persistence interpreter. Group creation, reassignment, bulk actions, partial-intersection selection, autoscroll and keyboard rectangle construction remain future refinements. This prototype checkpoint awaits the owner's visual decision and is not production integration or final mission acceptance.

## Fixed group boundary refinement

The owner chose full-node containment inside a fixed group frame. A grouped node may be previewed outside while dragging, with a red node/frame outline and an explicit rollback hint. Releasing outside restores that node's captured origin and emits no persistence command. The message asks the owner to detach the node before moving it out. Inclusive edge contact is valid. Escape restores the gesture snapshot. Free nodes remain unconstrained; missing group geometry blocks a node drop until explicitly detached.

Group geometry is now immutable layout state independent of member extrema. Inward movement and detachment do not shrink a frame. Whole-group translation moves the captured frame and member positions together, preserving size and relative offsets. Frame creation starts from the existing deterministic layout on legacy load; saved geometry is overlaid on later loads. No resizing, group creation, collision avoidance, automatic reassignment or reserved title-area rule is added in this slice.

JSON schema 3 stores explicit group bounds and reads versions 1 and 2. Reading does not migrate a document; a successful write does. Rejected drops preserve stored bytes. Accepted preview drops and detach requests save the coherent visible position/frame snapshot atomically through the existing file-lock/replace boundary, retaining unrelated stored identities and memberships. Storing all visible points prevents automatic placement of unsaved peers from changing a fixed layout on restart. Concurrent windows editing the same visible layout use last completed snapshot semantics; the file lock prevents partial documents and does not provide collaborative conflict resolution. Invalid geometry and unsupported version 4 are rejected without overwriting the file.

The existing ToolKit Flow composes typed constrained-drop decisions with translation and persistence. A captured NodeDragLimit distinguishes free, grouped and unavailable cases. NodeDropProblem carries the rejection reason; the view renders text and colors. Existing low-level translation actions remain provisional movement operations. The preview host sends node releases through FinishNode and whole-group releases through DropSet. This checkpoint awaits owner visual acceptance and remains separate from production integration and independent final review.

## Create a named group from a selection

The owner accepted the fixed-boundary checkpoint and authorized “Create group” in the temporary selection menu. A nonempty node selection opens an inline name editor in the same popup. An available default name is supplied. The editor displays the number of selected nodes and prior groups and explicitly states that selected nodes will change membership. Confirming creates one flat visual layout group. Cancel before confirmation has no write. Empty selections show the unavailable action and explain that at least one node is required.

Only selected node memberships change. Positions, connections, node kinds and unselected memberships stay intact. The new fixed frame uses the selected node extents with the existing padding and title space. Existing frames retain their geometry. Empty old groups are hidden while their saved metadata remains available. Group identity is independent of its display name. Names, member overrides and frames survive movement, detachment and reload.

A ToolKit Flow fragment validates the selection, name, identity and pending state, then describes an atomic create command. The displayed group is committed only after the matching successful write receipt. Failure preserves the previous memberships and definitions and permits retry. Duplicate and stale receipts cannot commit. Pointer editing pauses while creation is being saved. Cancelling the editor before confirmation is distinct from dismissing a popup after a write has already been requested; accepted writes drain through the existing effect boundary.

JSON schema 4 adds group titles and reads schemas 1–3. Reading does not migrate; successful writes do. Position/frame snapshots, selected membership overrides and the new title are stored atomically, retaining unrelated stored identities and definitions. Existing-ID conflicts and invalid metadata are rejected. Concurrent window snapshot semantics remain the previously documented limitation.

Group projection includes user definitions independently of node kind. It sorts large frames before small overlapping frames with a stable ID tie-break, and hit priority uses the same order. Stable group keys preserve Compose identity. Overlapping rectangles remain flat membership containers; geometric containment does not imply nested groups. The window now derives positions, regions, hit projection and initial framing from the same loaded state. The startup effect captures readiness as an immutable value, preventing an older effect from observing a later ready flag while retaining pre-load positions. This fixes a framing race discovered by the world-coordinate GUI scenario.

Renaming or deleting existing groups, empty-group creation, nesting, frame resizing, arbitrary membership editing and production IDEA integration remain subsequent refinements. This checkpoint awaits owner visual acceptance.

## Group action label refinement

The selection-menu action is labeled “Gruppe hinzufügen”; its name-editor confirmation is “Hinzufügen”. This renames the existing contextual action and preserves its validation, membership transfer and persistence semantics.

## Graph interaction contract

Owner refinement, 2026-12-24. This updates earlier menu proposals. Keep the existing Compose prototype, saved layout, group movement, fixed boundaries, detachment, area selection, keyboard access and UI 003 inspection cards. The following rounds describe target behavior. Each needs its own visual decision under the existing refinement process. Record any additional budget before starting it.

Left click acts on the target, usually by dragging. Right click opens its contextual editing menu. No persistent tool selection is required. Distinguish nodes, groups, edges, labels and background when resolving a gesture.

### UI 004.a · Membership from either end

- On a node, offer “Einer Gruppe zuordnen” with a new-group entry and existing groups. Keep explicit detachment.
- On a group, offer “Knoten hinzufügen” with eligible existing nodes. Both menus request the same typed membership change.
- Compare both paths for the same pair. Require the same result after reload. Cancellation or failed storage preserves the prior layout. Decide placement when a node cannot fit the fixed frame before implementing reassignment.

### UI 004.b · Directed connections

Right drag from a node or group previews a directed connection. Drop on a different node or group to connect in the draft. A group is itself an endpoint. Its members acquire no implied edges. Dropping on background discards the preview. Starting on a label does nothing. Starting on background retains the existing selection rectangle and group menu on release. Decide edge-origin drags and label drop targeting separately. Verify that a drag never also opens the click menu and that cancellation leaves no edge.

### UI 004.c · Contextual editing

Offer an edit dialog on every target, including background. Offer deletion options for each target except background. Background also offers “Knoten hinzufügen” to create a node. Distinguish this from adding an existing member to a group. Preview what deleting a group or a connected node would affect. Decide deletion and storage semantics before enabling changes. Limit comparisons to synthetic drafts. No gesture may remove a runtime component or alter mission history.

### Integration with the process

Carry these constraints into the [follow-up rounds](breed-lab-roadmap.md#graph-refinements-within-the-existing-sequence). They do not expand the current read-only production scope.

- Preserve distinct identities for definition, run, revision, component, role, agent and event. Project typed steps, flows, responsibility, state transitions and effect boundaries from the available evidence. Distinguish possible paths from observed handoffs. A draft edge never proves execution.
- For a question, show who asked whom and when, whose answer is pending and which event supports the display. Reuse the existing card for details and return to the same selection. A replay before the answer must reveal no later result. Missing evidence stays unknown.
- Keep process actions separate from layout and configuration commands in the same context menu. Only Breed may authorize and execute a command. Recheck target, revision and permissions at submission. A stale approval must leave the graph unchanged until refresh. Show completion only on authoritative evidence. Replay offers no execution.
- The editor must identify the applicable CSA Coding Manifest revision and expose relevant guidance at the affected element. Distinguish executable constraints from human review guidance. When a rule cannot be resolved, report the gap. Never turn prose into implicit runtime permissions. Keep validation and projection pure, with separate owners for persistence and execution.

### Extraction requirement for graph rendering

Design each graph refinement for later reuse as an Evoleq/ToolKit module. Keep these boundaries visible in the source before introducing separate build modules.

- Pure graph operations own geometry, layout, hit testing, membership, selection and typed gesture transitions. They must work without Breed, Compose, IntelliJ, a filesystem or a running process.
- Compose renders the projection and forwards input. Accept replaceable node content, labels and styling. Keep role semantics, manifest interpretation, permissions and event projection in Breed. Host adapters own dispatch, lifecycle, persistence and callbacks.
- Preserve ToolKit Evolution and Flow for transitions. Evaluate Storage over the existing observable state, lawful lenses for independent slices and a Store with a typed dispatcher. Keep coupled invariants in one transition. Use Action for request/result interactions where it simplifies the boundary. Do not send pointer samples through the IDE. Check the actual pinned APIs and packaging before adoption.
- Demonstrate reuse with a second, non-mission fixture using the same renderer and gestures without a Breed-specific branch. Verify that focused changes preserve unrelated state, cancelled edits emit no writes and late replies cannot update a disposed host. Compare the dependencies and code a reader must inspect for one new interaction against the current preview. Record extra plumbing as a cost.

These are design and verification requirements. Publishing, ToolKit changes and new plugin dependencies remain separate decisions.

The [UI 004.0.c consumer round](breed-lab-ui-004-0-c.md) applies these boundaries to the published ToolKit 0.8.0 graph model. It is prepared only and leaves the interaction rounds open.

### Recursive graph and independent layout

Owner clarification, 2026-12-24. Apply this to the extraction requirement and the interaction rounds above.

- A graph can contain child graphs recursively alongside nodes, groups and edges. Each label belongs to exactly one edge and remains individually selectable and editable. A graph may expose its labels through its edges. A node caption is node content. Groups remain special nodes. Membership never creates a child graph or an implicit connection.
- Background means the surface of the displayed graph. Resolve gestures in that graph's coordinate space. Opening a child changes the target of background editing, node creation and area selection. Returning to the parent must preserve its layout.
- Allow the frontend to supply layout and content rendering independently for graphs, nodes, edges, labels and groups. Measure rendered bounds through an explicit input to geometry. Routing and hit testing need no access to domain payloads. A content change may trigger measurement without silently overwriting manual layout.
- Persist geometry separately from topology and content. Join by stable graph and element identities scoped to the layout view. Positions, sizes, routes and label anchors can vary by view. Titles, memberships, endpoints, label ownership and domain payloads stay outside geometry. Keep visual-only grouping metadata separate from runtime semantics.
- The prototype's GraphLayout schema 4 still bundles positions and frames with memberships and group titles. Plan a lossless compatibility path for existing layouts before changing the writer. No schema change is made here.

Acceptance examples for the proposed architecture round: load one graph with two layouts, edit an edge label without rewriting either geometry document, then move its anchor in one view without changing content or the other view. Use identical local node IDs in parent and child. Creating a node on the child background must leave the parent untouched. Verify legacy group titles and membership survive migration. Cross-graph connections and inline child rendering remain open design choices.

### Edge skeleton

An edge has a geometric skeleton composed of Tail (source attachment), Body (routed path) and Tip (target attachment). The frontend can style each part independently. A visible arrowhead is one possible rendering of the Tip.

Proposed label contract: the edge owns zero or more labels. The Body provides their geometric anchors. Store each label's placement by stable identity in the view layout, independently of its text. For example, a relative distance along the path and a perpendicular offset keep a label near the same fraction of the route after rerouting. Verify that changing the route preserves label identity and content, and editing text preserves the saved anchor. Define a fallback for a zero-length path before implementing placement.

### Geometry extension checks for the skeleton

Keep Tail, Body and Tip as the interaction vocabulary. Separate endpoint attachment, path shape and marker appearance. Treat the following as design checks for future tools, outside current implementation scope.

- Preserve the user's layout intent separately from the resolved path. A node reference identifies the endpoint. A boundary anchor specifies where to attach in local coordinates. An arrival rule can select a free tangent or the inward normal. A normal constraint fixes direction while leaving handle length independent. Switching to a free angle must be explicit.
- Derive the path from measured outlines and layout intent in one pure operation. Have the renderer, hit testing, marker orientation and label placement consume that same result. Distinguish edge parts in hit results while retaining the owning edge ID. Keep temporary handles and sampled paths out of persisted intent.
- Check the design by moving and resizing an ellipse, sliding a tip around its outline, then approaching a rectangle corner. Preserve attachment and the selected rule. Specify the side at a corner or report ambiguity. A zero-length handle supplies no tangent. Keep curve parameter derivatives separate from animation speed and normalized path length.
- Compare a straight segment with one cubic segment before generalizing. Preserve the current polyline as a valid path. Avoid a general constraint solver until a concrete interaction requires it.

## UI 004.d preparation after the title slice

UI 004.c is DONE and integrated on `a31b976`; its accepted slice covers session-only synthetic node titles, with existing draft-edge caption editing retained. [UI 004.d](breed-lab-ui-004-d.md) proposes the next bounded contextual comparison for existing group titles. Target kind, definition ownership and persistence must be decided during planning. This extends the existing interaction contract without reopening accepted membership, connection or conversation design. Prepared only; production adoption and broader creation/deletion remain open.


## UI004.d accepted and first production-adoption proposal

UI004.d is DONE on `96fa5b13a8e9e2125d3f21a354829e0c3ae1e664` at revision64 and integrated here by fast-forward, preserving both histories without a merge commit. Parent CI: [Core SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207408) and [Lab SUCCESS](https://github.com/evoleq/breed/actions/runs/52491207421), exact `96fa5b1`. Custom group-title JSON persistence, uncertainty/recovery and ordinary null-mode Reload are accepted gallery behavior; existing node title, memberships, connections, labels and source authority remain. No production editing is enabled by this integration.

[UI004.e](breed-lab-ui-004-e.md) prepares a proposed first read-only Tool Window graph adoption. Independent planning must select the smallest consumer/extraction and explicit read-only/layout scope. This does not start the mission or reopen the accepted conversation/graph design. Existing maintenance/evidence follow-ups and historical deviations remain explicit. No merge to main or IDE installation here.


## UI004.e integrated; UI004.f prepared · 2026-12-30

UI004.e is DONE on `1b5a03c`. Parent `4887a5e` integrates it with the Reload-feedback fix `c1bdfcb`, preserving both histories. Exact parent [Core](https://github.com/evoleq/breed/actions/runs/52699129778) and [Lab](https://github.com/evoleq/breed/actions/runs/52699129938) CI passed, with 382 Lab tests, packaging, Plugin Verifier, ZIP provenance and installed IDEA smoke. Its shared renderer and opt-in independent synthetic Demo Preview are production code; real Replay graph adoption remains separate. Current Replay still uses ComponentGraph.

[UI004.f — Read-only Replay graph adoption](breed-lab-ui-004-f.md) is prepared only on `4887a5e`. The proposed next slice uses the existing authoritative replay prefix and shared renderer, preserves old/new comparison and existing navigation/inspection, and plans private missions001–004 acceptance. Exact boundary, lifecycle/revision admission and economical visual gates require independent planning and human approval. No runtime, dispatch or implementation has started. Preserve UI 003, Demo Preview and the Reload-feedback fix; no main merge or installation is implied.

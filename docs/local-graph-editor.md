# Local graph editor

Open **Breed Lab → Graph Editor → Editor öffnen / anzeigen**. The editor opens
in a separate window. Pressing the button again focuses the existing window.
Closing the window keeps the IDE running; reopening starts a fresh editor session.

This is a local diagram editor. Mission and Replay views retain their existing
read-only graph contracts. Editing this diagram does not approve a mission or
modify runtime state, permissions or journals.

The editor reuses the accepted Compose implementation, its pure graph transitions,
ToolKit 0.8.0 projection and JSON interchange, and the existing storage queue.
The Compose gallery delegates to this same product implementation.

- Left drag moves nodes and groups. Members move with their group.
- Right click opens the applicable context menu. Group membership and group
  creation use the existing selection, confirmation and collision rules.
- Right drag from a node or group starts a connection. Labels appear on edges.
- Fit, zoom and pan use the accepted graph geometry and hit scene.
- Layout and group titles are stored in the IDE configuration directory under
  `breed-lab/graphs/<project-path-sha256>.json`, outside the project checkout.
- New connections and node titles currently live only in the open session.
  They are not restored by reopening the editor. The window states this limit.

An IntelliJ project service owns the window, so project closure and plugin unload
both dispose its owner. Disposal requests a normal window close,
allowing the existing storage queue to drain. Error reporting and window lifetime
belong to the IntelliJ adapter; domain transitions and diagram storage remain
independent of IntelliJ services. This does not guarantee persistence after an
abrupt process termination.

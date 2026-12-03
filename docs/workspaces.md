# Project-owned workspace management

All additional local agent checkouts must live beneath a configured workspace root, grouped by project, mission/ticket and participant. Never scatter new worktrees next to the original project. An example layout (the root is a deployment decision, not a hard-coded global location):

    breed-workspaces/
      example-project/
        T-1/
          implementor/
          reviewer/
        T-2/
          implementor/
          reviewer/

Keep the existing human/IDE checkout intact. Existing experiment worktrees are not moved automatically. The configured root is local to the host; remote runners may provision equivalent isolated workspaces on their own host. It is not a central agent service.

## Kotlin API

    val layout = WorkspaceLayout(Path.of("/your/managed/workspaces"))
    val workspaces = GitWorkspaces(Path.of("/your/project"), layout)
    val implementation = workspaces.provision(
        WorkspaceKey("example-project", "T-1", "implementor"),
        Checkout.Branch("feature/ticket")
    )
    val review = workspaces.provision(
        WorkspaceKey("example-project", "T-1", "reviewer"),
        Checkout.Detached(exactCommitSha)
    )
    val inventory = workspaces.inventory("example-project")

The existing local branch must be created/approved separately. The review uses an exact SHA. Breed asks Git to create an ordinary linked worktree, never a forced checkout. A path collision or already occupied branch is an error, not permission to overwrite anything. The original checkout is not switched. Git inventory exposes path, branch, HEAD, detached, locked and prunable flags. It is read-only and derives from Git's authoritative worktree list. Workspaces outside the configured project root are not included in the managed inventory, but remain visible through allWorktrees().

Use the returned git.path as the workingDirectory of the appropriate ProcessEnvironment. Workspace creation is explicitly invoked by the project; the current Runner does not provision worktrees automatically.

## Lifecycle and safety

Before live integration, add project-level lifecycle coordination, dirty/unknown state inspection, explicit release/archive records, and safe removal only with authorization after preserving uncommitted changes, branches and test evidence. Keep mission journals, claims and credentials in a separate protected runtime area, not inside an agent-writable checkout. Never use force, automatic prune, branch deletion, reset, stash or migration to resolve a collision. Do not copy ignored credentials between worktrees. Git is not a security sandbox: checkout filters and repository configuration may be effectful. The current adapter is for trusted repositories and private roots; no multi-host lock or protection against adversarial concurrent filesystem changes. The default executable path and hook suppression target Unix-like hosts; Windows support is not verified. There is no global registry or automatic cleanup, and Git inventory does not include unrelated repositories until their corresponding GitWorkspaces instance is queried.

No existing projects or worktrees were moved by adding this library.

## Use managed worktrees from a runner

Wrap a `RunnerSpec` environment with `managedWorktree`. The workspace key uses the project, mission and participant ID. The project supplies the branch for implementation and the baseline commit for review planning. In the review phase it selects the exact commit from the task handover.

    val reviewerEnvironment = managedWorktree(project, workspaces, checkout = { task ->
        Checkout.Detached(task.handover?.commit ?: baseCommit)
    }) { path ->
        reviewerEnvironmentAt(path)
    }

The runner claims a turn before provisioning or reusing its worktree. A registered branch workspace is reused at its current branch head. A detached reviewer workspace can advance to a new candidate only when clean. Unexpected branches, local modifications, locked worktrees and unrelated paths require inspection. The adapter does not move or remove existing worktrees.

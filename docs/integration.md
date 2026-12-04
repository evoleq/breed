# Project integration

## Current prototype: Kotlin / Gradle composite

Check out Breed separately, on a reviewed commit. With the current module names, the consuming project's settings.gradle.kts can include the build:

```kotlin
includeBuild("../breed")
```

And its build.gradle.kts can declare:

```kotlin
dependencies {
    implementation("org.evoleq.breed:core:0.1.0-SNAPSHOT")
    implementation("org.evoleq.breed:workflow:0.1.0-SNAPSHOT")
    implementation("org.evoleq.breed:runner:0.1.0-SNAPSHOT")
}
```

Gradle composite dependency substitution uses the current project group and names. This is a proposed integration example, not yet tested with Gradle in a consumer. The core requires no GitHub, Jira, model API, or Evoleq binary dependency. The current Agent interface is for pure simulation. The runner module adds a local durable dispatch and subprocess boundary; see [runner integration](runner.md) for the actual API and remaining limits.

## Target library distribution

Publish versioned, independently consumable modules (proposed coordinates: org.evoleq.breed:breed-core and org.evoleq.breed:breed-workflow). The final artifact names, publishing configuration and compatibility policy need to be implemented and verified. Do not depend on these planned coordinates until an actual release is available.

## Target language-independent integration

A project owns its own cooperation configuration, prompts, policies, and runtime. Proposed example:

```text
project/
  .breed/
    cooperation.yaml
    agents/
      implementor.md
      reviewer.md
    policies/
  src/
  tests/
```

A future CLI or embeddable adapter could start a mission, process a handover, or apply a human decision or verification receipt, persist state and exit. It could be invoked from local scripts, a container, a self-hosted runner or CI. The CLI, YAML schema and model-specific adapters are not implemented. Local file-backed mission persistence and subprocess execution are available in the runner module. GitHub Actions is optional, not part of the protocol.

## Coupling cooperation and verification

The project controls its own verification policy. A separate verification system reports an authenticated receipt for the exact revision and policy. A successful receipt enables the next admissible cooperation transition, not automatic production deployment. A failed receipt permits a scoped correction cycle. A human question suspends the dependent path; no live runner needs to wait. Independent work may continue in future composed protocols.

Keep credentials, private prompts and project data within the adopting project's trust boundary. The generic library never requires an organization's GitHub access. A distributed deployment needs explicit mission identity, authority, concurrency control, durable idempotency, and auditable evidence; the prototype currently models only a single cooperation state and pure transitions. No central hosted coordinator is required.

## Managed workspaces

Additional agent checkouts belong under a project-configured workspace root, grouped by project, mission and participant. See [workspace management](workspaces.md) for the Git worktree adapter and lifecycle limits.

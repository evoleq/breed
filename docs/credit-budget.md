# Credit budget for Breed missions

Breed must make the cost decision before each provider dispatch. The mission owner may configure a credit budget in the Gradle DSL or supply one at launch. A launch value overrides the configured value for that run and must be recorded with the mission event. If neither source supplies a value, Breed asks the authenticated human operator before dispatch.

The accepted choices are a finite nonnegative credit amount or an explicit `unlimited` setting. An absent value never means unlimited. Changing a finite budget, including changing it to unlimited, requires a new human decision tied to the current mission and revision. The operator can also choose to wait for the account quota to reset without spending credits.

For a finite budget, Breed records the account credit balance immediately before and after each provider turn and samples it during a long turn. It stops before the next turn when the observed consumption reaches the approved amount. A configurable safety margin triggers a precautionary stop earlier. The display includes the approved amount, observed balance difference, remaining allowance, rate-limit state, and the fact that provider accounting can be delayed. Account-wide balance changes cannot be attributed precisely to one mission.

The provider API currently offers no verified hard cap for a single Codex turn. Breed must disclose that limitation when requesting approval for a credit-funded turn. Monitoring and process termination reduce exposure but cannot guarantee a strict cap. An `unlimited` setting removes Breed's credit stop only. Provider rate limits and normal human process gates remain in force.

Persist the decision and measured values in private mission state so recovery and later evaluation use the same budget. Never log credentials, authentication files, or account identifiers. The local SMA-631/632 experiment used a one-turn wrapper and observed an account-wide decrease of 62.22 credits. That wrapper is evidence for this requirement, not the finished portable implementation.

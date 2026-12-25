# Breed signed-decision test

Use Java 21 with the Ed25519 provider and a writable private temporary
directory on a filesystem that supports file locking and atomic moves.
Extract the complete archive. From the directory containing this file
run the following command on Linux, macOS or Windows.

```sh
java -cp "lib/*" org.evoleq.breed.pilot.AuthorityTestKt
```

Expect exit 0 and a line beginning with `PASS signed Pilot approvals`.
Record the archive SHA-256, Java version, OS, exit code and output.
Keep a failed run's diagnostic private until reviewed for machine paths.

The test uses disposable keys and local synthetic mission data. It requires
no external configuration or account. It exercises signed approvals and
verification receipts through the Pilot command parser. It starts no role
and grants no live permission. A full sandbox preflight requires a separate
deployment. See `docs/experiments/authority.md` in the matching Breed source.

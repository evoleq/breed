# SMA-475 sandbox feasibility trial

On 2026-12-18 we tested the probe from `docs/bees-n-drones-mcp.md` in a
separate checkout of `experiment/local-pilot-roles` at `132accf`. We used
Codex CLI 0.172.0 and Bubblewrap 0.11.1. No role ran. The last observed
`breed_status` for `solawi-bid` was revision 0, phase `REVIEWER_PLAN`.

**Decision for the pilot.** Keep role dispatch blocked on the tested Docker
configuration. The VM result establishes that the file access check can work
on this host. Security equivalence and portability remain open.

## Observations

| Environment | Probe exit | Evidence |
| --- | --- | --- |
| Native Docker 27.3.1, runc, pilot Compose settings | 1 | Bubblewrap failed before the file check. Namespace creation returned EPERM. |
| Disposable QEMU 8.2.2 guest with KVM, Linux 6.8.0-155-generic | 0 | Repeated fresh boots produced permission denied for the protected file and a successful read of a control file. |

On Docker, ordinary clone succeeded. Adding either NEWUSER or NEWNS to
an invalid clone request changed EINVAL to EPERM. Even unshare(0) returned
EPERM. This matches the [built-in seccomp rules](https://github.com/moby/moby/blob/v27.3.1/profiles/seccomp/default.json)
with all capabilities dropped. The enforced [docker-default AppArmor profile](https://github.com/moby/moby/blob/v27.3.1/profiles/apparmor/template.go)
also denies mounts. We did not isolate a separate AppArmor failure.

The guest ran selected binaries from the pilot image directly, with two
virtual CPUs, 1536 MiB RAM, no network, no host shares, no credentials and
no mission data. UID/GID were 10001, capabilities were empty, no-new-privileges
was set, the root filesystem was read-only and temporary directories were
mounted nosuid,nodev,noexec. Host and Docker policies stayed unchanged.

The VM provided a different isolation boundary. The guest launcher had no
seccomp filter. The Codex sandbox had one active filter and reported an
unconfined AppArmor label. The guest user namespace restriction was 0 while
the host's was 1. This was a standalone probe outside Compose. It did not
exercise role mounts, journal protection, credential isolation or a live turn.

## Smallest useful next experiment

Use the [portable execution requirements](../portable-execution.md) as the
acceptance criteria for the next trial. The observations above cover only
part of the required checks.

1. Keep the probe independent of the runtime. Supply the executable and
   runtime configuration externally. Keep IDE cache paths, socket names,
   local usernames and VM tooling out of Breed's core and project defaults.
2. Version the probe and its control check. Verify the protected file is
   readable before sandboxing, a second file remains readable inside, and
   the protected read fails specifically with permission denied. A negated
   grep alone also succeeds on unrelated errors. Check the guest result and
   control marker, since a successful VM shutdown can hide a failed probe.
3. Rebuild from pinned inputs on a clean second machine or isolated CI
   runner. Use the intended role environment with synthetic journal and
   credential files. Verify the required restrictions before dispatch.
   Report missing prerequisites explicitly and keep dispatch blocked on
   failure. Avoid automatic fallback to weaker profiles.

The local VM builder and test image are temporary experiment artifacts.
KVM is one tested option. This experiment establishes no KVM dependency
for Breed and provides no cross-host reproduction yet.

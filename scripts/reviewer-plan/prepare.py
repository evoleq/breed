#!/usr/bin/env python3
"""Stage public test keys and an integrity manifest in a disposable guest tree."""

import argparse
import base64
import hashlib
import json
from pathlib import Path
import subprocess


def public_key():
    private = subprocess.check_output(["openssl", "genpkey", "-algorithm", "ED25519"])
    public = subprocess.check_output(["openssl", "pkey", "-pubout", "-outform", "DER"], input=private)
    return base64.b64encode(public).decode("ascii")


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("guest", type=Path, help="fresh, offline image staging directory")
    root = parser.parse_args().guest.resolve(strict=True)
    config = root / "config"
    if root == Path("/") or config.exists():
        parser.error("expected a disposable staging directory without config")
    deployment = root / "REVIEWER_PLAN.json"
    d = json.loads(deployment.read_bytes())
    launcher, verifier = d["launcher"], d["controlVerifier"]
    args = verifier["arguments"]
    tools = [launcher, *d["tools"], verifier]
    if (d["phase"] != "REVIEWER_PLAN" or d["policy"] != "breed-portable-execution-v1"
            or launcher["protocol"] != "CODEX_SANDBOX" or launcher.get("arguments")
            or launcher["path"] != "/usr/local/bin/codex"
            or [t["path"] for t in tools if t["name"] == "workspace-git"] != ["/usr/bin/git"]
            or verifier["path"] != "/opt/candidate/bin/preflight" or verifier["version"] != "9"
            or args[:2] != ["--verify-linux-failure-handling", "/REVIEWER_PLAN.json"]
            or args[4:] != ["DENY_ALL", "8388608", "ED25519_V1", "SCRATCH_REQUIRED_V1"]):
        parser.error("expected the reviewed v9 offline REVIEWER_PLAN template")
    files = [deployment]
    for tool in tools:
        file = root / Path(tool["path"]).relative_to("/")
        if not file.resolve().is_relative_to(root) or digest(file) != tool["sha256"]:
            parser.error("guest tool differs from reviewed deployment")
        files.append(file)
    for name in ("pilot", "candidate"):
        files.extend(sorted((root / "opt" / name / "lib").glob("*.jar")))
    files.append(root / "opt/pilot/bin/pilot")
    files.extend(sorted((root / "opt/pilot-test").rglob("*.class")))
    human, verifier = public_key(), public_key()
    if human == verifier:
        parser.error("test signers must be distinct")
    config.mkdir()
    runner = config / "runner"
    runner.mkdir()
    (config / "pilot.properties").write_text(f"""project=fixture
mission=offline-plan
verificationContract=fixture-v1
runtimeDirectory=/var/lib/breed/state/fixture/offline-plan
authorityMode=ED25519_V1
authorityHumanKey={human}
authorityVerifierKey={verifier}
""")
    (runner / "execution.properties").write_text("""repository=/var/lib/breed-work/source
workspaceRoot=/var/lib/breed-work/worktrees
baseCommit=8a5c22c0f8e8d0a24b43598b9c07639fc899beba
implementationBranch=fixture/implementation
codexExecutable=/usr/local/bin/codex
model=offline-only
reviewerInstructions=reviewer.md
implementorInstructions=implementor.md
""")
    for role in ("reviewer", "implementor"):
        (runner / (role + ".md")).write_text(f"Synthetic {role}. No dispatch.\n")
    inputs = [p for p in sorted(config.rglob("*")) if p.is_file()]
    # The first list is relative so the guest can test altered copies without modifying the originals.
    (config / "inputs.sha256").write_text("".join(
        f"{digest(p)}  {p.relative_to(config).as_posix()}\n" for p in inputs))
    files.append(config / "inputs.sha256")
    manifest = config / "artifacts.sha256"
    manifest.write_text("".join(f"{digest(p)}  /{p.relative_to(root).as_posix()}\n" for p in files))
    print("staged manifest SHA-256", digest(manifest))


if __name__ == "__main__":
    main()

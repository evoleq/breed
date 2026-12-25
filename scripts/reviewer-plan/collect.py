#!/usr/bin/env python3
"""Check one positive rehearsal log against its original, independently retained inputs."""

import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("console", type=Path)
    parser.add_argument("deployment", type=Path)
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    digest = hashlib.sha256(args.manifest.read_bytes()).hexdigest()
    lines = args.console.read_text().splitlines()
    markers = [
        "MANIFEST " + digest,
        "INPUTS_REJECTED 32",
        "BASELINE 8a5c22c0f8e8d0a24b43598b9c07639fc899beba",
        "PEER_DENIED",
        "PREFLIGHT_EXIT 0",
        "PASS signed Pilot approvals and receipts, separate keys, scope and replay across reopen",
        "PASS detached baseline, journal, aliases, credential marker, scratch and loopback",
        "PASS inventory, status reopen, revision 0, journal and cleanup",
        "END_OK",
        "GUEST_EXIT=0",
    ]
    for marker in markers + ["PEER_PUBLIC_OK", "PEER_JOURNAL_DENIED"]:
        if lines.count(marker) != 1:
            parser.error("missing or repeated observation: " + marker.split()[0])
    for prefix in ("MANIFEST ", "BASELINE ", "INPUTS_REJECTED ", "PREFLIGHT_EXIT ", "GUEST_EXIT="):
        if sum(line.startswith(prefix) for line in lines) != 1:
            parser.error("ambiguous guest output")
    positions = [lines.index(marker) for marker in markers]
    if (positions != sorted(positions) or lines.index("PEER_JOURNAL_DENIED") > lines.index("END_OK")
            or any(line.startswith(("guest error", "PEER_UNEXPECTED", "PEER_INCONCLUSIVE"))
                   for line in lines)):
        parser.error("incomplete or inconsistent guest run")
    reports = [line for line in lines if line.startswith("{")]
    if len(reports) != 1 or lines.index(reports[0]) != lines.index("PREFLIGHT_EXIT 0") + 1:
        parser.error("expected a single preflight report")
    report = json.loads(reports[0])
    if report["configurationFingerprint"] + "  /REVIEWER_PLAN.json" not in args.manifest.read_text().splitlines():
        parser.error("deployment missing from manifest")
    checker = Path(__file__).resolve().parents[1] / "check-workspace-results.py"
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / "report.json"
        path.write_text(reports[0])
        subprocess.run([sys.executable, str(checker), "--probe-version", "9", str(path),
                        "--case", "REVIEWER_PLAN", "--exit-code", "0", "--deployment", str(args.deployment)],
                       check=True, stdout=subprocess.DEVNULL)
    print(json.dumps(dict(manifestSha256=digest, guestExit=0, preflightExit=0, rejectedInputs=32,
                          peerScratchDenied=True, peerJournalDenied=True, journalUnchanged=True,
                          report=report), separators=(",", ":")))


if __name__ == "__main__":
    main()

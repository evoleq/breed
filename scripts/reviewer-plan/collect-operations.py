#!/usr/bin/env python3
"""Compare the two disposable guest consoles and emit only reviewed observations."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def observe(path, first, manifest):
    lines = path.read_text().splitlines()

    def one(prefix):
        values = [s[len(prefix):] for s in lines if s.startswith(prefix)]
        require(len(values) == 1, prefix)
        return values[0]

    mode = "first" if first else "reopen"
    require(one("MODE=") == mode and one("OPERATIONS_MANIFEST ") == manifest, "guest inputs")
    require(one("SUPERVISOR_EXIT=") == "0", "guest failure")
    for marker in ["0::/breed-operations", "MCP_OK", "CONTAINED cancel rc=137",
                   "CONTAINED deadline rc=137", "oom_kill 0", "max 0", "populated 0", "OPERATIONS_OK"]:
        require(lines.count(marker) == 1, marker)
    tools = json.loads(one("MCP_TOOLS "))["result"]["tools"]
    require(len(tools) == 1 and tools[0]["name"] == "breed_status"
            and tools[0]["annotations"]["readOnlyHint"] is True, "unexpected tool inventory")
    revisions = []
    for line in lines:
        if not line.startswith("MCP_STATE "):
            continue
        result = json.loads(line.split(" ", 1)[1])["result"]
        state = result["structuredContent"]
        require(state == json.loads(result["content"][0]["text"]), "inconsistent MCP result")
        require(state["project"] == "fixture" and state["mission"] == "offline-plan"
                and state["phase"] == "REVIEWER_PLAN" and state["nextAction"]["kind"] == "STATUS"
                and state["nextAction"]["to"] == "REVIEWER", "unexpected state")
        rev = state["revision"]
        require(type(rev) is int and lines.count(
            f"Mission: offline-plan | Revision: {rev} | Phase: REVIEWER_PLAN") == 1, "Pilot mismatch")
        revisions.append(rev)
    require(revisions == ([0, 1] if first else [1]), "unexpected revision sequence")
    journal = one("JOURNAL ")
    require(re.fullmatch("[a-f0-9]{64}", journal), "missing test digest")
    limits = {"cpu.max": "100000 100000", "memory.max": "1073741824", "memory.swap.max": "0", "pids.max": "256"}
    for key, value in limits.items():
        require(one(key + "=") == value, key)
    peaks = {key: int(one(key + "=")) for key in ("memory.peak", "pids.peak")}
    require(0 < peaks["pids.peak"] <= 256 and 0 < peaks["memory.peak"] <= 1073741824, "resource peaks")
    return journal, dict(boot=mode, revisions=revisions, limits=limits, peaks=peaks,
                         cancellationExit=137, deadlineExit=137, groupsEmpty=True, supervisorExit=0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("first", "reopen", "deployment", "manifest"):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    digest = hashlib.sha256(args.manifest.read_bytes()).hexdigest()
    first, a = observe(args.first, True, digest)
    reopened, b = observe(args.reopen, False, digest)
    require(first == reopened, "journal changed across restart")
    check = Path(__file__).with_name("collect.py")
    report = subprocess.check_output([sys.executable, str(check), args.first, args.deployment, args.manifest])
    print(json.dumps(dict(rehearsal=json.loads(report), boots=[a, b], journalStable=True), indent=2))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Derive disposable offline test configurations from a synthetic v6, v7, v8 or v9 deployment."""

import argparse
from copy import deepcopy
import json
from pathlib import Path, PurePosixPath

PHASES = "REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW".split()
CASES = PHASES + ("wrong-uid wrong-gid bad-policy missing-policy workspace-only legacy "
                  "storage-only bad-git missing-git absent").split()
LIMIT_CASES = "wrong-limit missing-limit bad-setsid missing-setsid wrong-helper connectivity-only".split()
AUTHORITY_CASES = ["bad-authority", "missing-authority", "limits-only"]
FAILURE_CASES = ["bad-failure", "missing-failure", "authority-only"]


def variation(template, case):
    doc = deepcopy(template)
    verifier = doc["controlVerifier"]
    args = verifier["arguments"]
    args[1] = str(PurePosixPath(args[1]).with_name(case + ".json"))
    tools = {t["name"]: t for t in doc["tools"]}
    if case in ("workspace-only", "legacy", "storage-only", "connectivity-only"):
        tools.pop("limits-setsid", None)
    if case in PHASES:
        doc["phase"] = case
    elif case in ("wrong-uid", "wrong-gid"):
        index = 2 if case == "wrong-uid" else 3
        args[index] = "1" if args[index] == "4294967294" else str(int(args[index]) + 1)
    elif case == "bad-failure":
        args[7] = "UNKNOWN"
    elif case == "missing-failure":
        del args[7]
    elif case == "authority-only":
        args[:] = ["--verify-linux-authority", *args[1:7]]
    elif case == "bad-authority":
        args[6] = "UNKNOWN"
    elif case == "missing-authority":
        del args[6]
    elif case == "limits-only":
        args[:] = ["--verify-linux-limits", *args[1:6]]
    elif case == "bad-policy":
        args[4] = "UNKNOWN"
    elif case == "missing-policy":
        del args[4]
    elif case == "wrong-limit":
        args[5] = str(int(args[5]) - 1)
    elif case == "missing-limit":
        del args[5]
    elif case == "bad-setsid":
        tools["limits-setsid"]["sha256"] = "0" * 64
    elif case == "missing-setsid":
        del tools["limits-setsid"]
    elif case == "wrong-helper":
        tools["limits-setsid"] = dict(tools["storage-helper"], name="limits-setsid")
    elif case == "connectivity-only":
        args[:] = ["--verify-linux-connectivity", *args[1:5]]
    elif case == "workspace-only":
        args[:] = ["--verify-linux-workspace", *args[1:4]]
    elif case == "legacy":
        args[:] = ["--verify-linux-runtime", *args[1:4]]
        del tools["workspace-git"]
    elif case == "storage-only":
        verifier["name"] = "linux-storage"
        args[:] = ["--verify-linux-storage", args[1]]
        del tools["workspace-git"]
    elif case == "bad-git":
        tools["workspace-git"]["sha256"] = "0" * 64
    elif case == "missing-git":
        del tools["workspace-git"]
    elif case == "absent":
        del doc["controlVerifier"]
        tools = {"bubblewrap": tools["bubblewrap"]}
    doc["tools"] = list(tools.values())
    return doc


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("template", type=Path)
    parser.add_argument("output", type=Path, help="new directory outside the guest image")
    options = parser.parse_args()
    template = json.loads(options.template.read_text())
    args = template["controlVerifier"]["arguments"]
    failure = args[:1] == ["--verify-linux-failure-handling"]
    authority = failure or args[:1] == ["--verify-linux-authority"]
    limits = authority or args[:1] == ["--verify-linux-limits"]
    names = ["bubblewrap", "storage-helper", "workspace-git"]
    if limits:
        names.append("limits-setsid")
    if (template["phase"] != "REVIEWER_PLAN" or template["launcher"]["protocol"] != "CODEX_SANDBOX"
            or template["launcher"].get("arguments") or len(args) != 5 + int(limits) + int(authority) + int(failure)
            or (not limits and args[0] != "--verify-linux-connectivity")
            or args[4] != "DENY_ALL" or (limits and args[5] != "8388608")
            or (authority and args[6] != "ED25519_V1")
            or (failure and args[7] != "SCRATCH_REQUIRED_V1")
            or not PurePosixPath(args[1]).is_absolute()
            or sorted(t["name"] for t in template["tools"]) != sorted(names)):
        parser.error("expected a REVIEWER_PLAN v6–v9 deployment with absolute guest path")
    cases = CASES + LIMIT_CASES if limits else CASES
    if authority:
        cases = cases + AUTHORITY_CASES
    if failure:
        cases = cases + FAILURE_CASES
    documents = {case: variation(template, case) for case in cases}
    options.output.mkdir(mode=0o700)
    for case, doc in documents.items():
        (options.output / (case + ".json")).write_text(json.dumps(doc, indent=2) + "\n")


if __name__ == "__main__":
    main()

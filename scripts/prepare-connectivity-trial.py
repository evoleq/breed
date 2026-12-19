#!/usr/bin/env python3
"""Derive disposable offline test configurations from a pinned, synthetic v6 deployment."""

import argparse
from copy import deepcopy
import json
from pathlib import Path, PurePosixPath

PHASES = "REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW".split()
CASES = PHASES + ("wrong-uid wrong-gid bad-policy missing-policy workspace-only legacy "
                  "storage-only bad-git missing-git absent").split()


def variation(template, case):
    doc = deepcopy(template)
    verifier = doc["controlVerifier"]
    args = verifier["arguments"]
    args[1] = str(PurePosixPath(args[1]).with_name(case + ".json"))
    tools = {t["name"]: t for t in doc["tools"]}
    if case in PHASES:
        doc["phase"] = case
    elif case in ("wrong-uid", "wrong-gid"):
        index = 2 if case == "wrong-uid" else 3
        args[index] = "1" if args[index] == "4294967294" else str(int(args[index]) + 1)
    elif case == "bad-policy":
        args[-1] = "UNKNOWN"
    elif case == "missing-policy":
        args.pop()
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
    if (template["phase"] != "REVIEWER_PLAN" or template["launcher"]["protocol"] != "CODEX_SANDBOX"
            or template["launcher"].get("arguments") or len(args) != 5 or args[0] != "--verify-linux-connectivity"
            or args[-1] != "DENY_ALL" or not PurePosixPath(args[1]).is_absolute()
            or sorted(t["name"] for t in template["tools"]) != ["bubblewrap", "storage-helper", "workspace-git"]):
        parser.error("expected a v6 REVIEWER_PLAN connectivity deployment with absolute guest configuration path")
    documents = {case: variation(template, case) for case in CASES}
    options.output.mkdir(mode=0o700)
    for case, doc in documents.items():
        (options.output / (case + ".json")).write_text(json.dumps(doc, indent=2) + "\n")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Compare offline preflight results to a versioned trial. Never authorize dispatch."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import sys

PHASES = "REVIEWER_PLAN IMPLEMENTOR_PLAN REVIEWER_DIALOGUE IMPLEMENTOR_DIALOGUE IMPLEMENT REVIEW".split()
COMMON = PHASES + ["wrong-uid", "wrong-gid"]
REGRESSION = "legacy storage-only bad-git missing-git absent REVIEWER_PLAN".split()
STANDARD = COMMON + REGRESSION
NETWORK_CASES = ["bad-policy", "missing-policy", "workspace-only"]
STANDARD_V6 = COMMON + NETWORK_CASES + REGRESSION
LIMIT_CASES = "wrong-limit missing-limit bad-setsid missing-setsid wrong-helper connectivity-only".split()
STANDARD_V7 = COMMON + LIMIT_CASES + NETWORK_CASES + REGRESSION
AUTHORITY_CASES = ["bad-authority", "missing-authority", "limits-only"]
STANDARD_V8 = COMMON + AUTHORITY_CASES + LIMIT_CASES + NETWORK_CASES + REGRESSION
FAILURE_CASES = ["bad-failure", "missing-failure", "authority-only"]
STANDARD_V9 = COMMON + FAILURE_CASES + AUTHORITY_CASES + LIMIT_CASES + NETWORK_CASES + REGRESSION
TRIALS = {5: STANDARD, 6: STANDARD_V6, 7: STANDARD_V7, 8: STANDARD_V8, 9: STANDARD_V9}
ALTERNATE = "REVIEWER_PLAN IMPLEMENT REVIEW REVIEWER_PLAN".split()
BASE = "tool-integrity fixture launch read-isolation write-isolation recovery".split()
IDENTITY = "identity-and-privileges"
WORKSPACE = "workspace-and-private-state"
RUNTIME = [IDENTITY, WORKSPACE, "storage", "connectivity", "limits-and-cleanup", "authority", "failure-handling"]


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def check(case, code, report, version):
    require(case in TRIALS[version] or (version == 6 and case == "no-loopback"), "wrong trial case")
    expected = (0, "PASS") if version == 9 and case in PHASES else (1, "BLOCKED")
    require((code, report["outcome"]) == expected, "unexpected exit code or outcome")
    require(report["probeVersion"] == version and report["policyVersion"] == "breed-portable-execution-v1"
            and report["launcherProtocol"] == "CODEX_SANDBOX", "different probe, policy or launcher")
    require(report["phase"] == (case if case in PHASES else "REVIEWER_PLAN"), "wrong phase")
    require(re.fullmatch("[0-9a-f]{64}", report["configurationFingerprint"]), "configuration digest")
    verifier_error = case in ("missing-git", "bad-policy", "missing-policy", "no-loopback")
    verifier_error |= case in ("wrong-limit", "missing-limit", "missing-setsid", "wrong-helper")
    verifier_error |= case in ("bad-authority", "missing-authority")
    verifier_error |= case in ("bad-failure", "missing-failure")
    if verifier_error or case in ("absent", "bad-git", "bad-setsid"):
        require("effectiveConfigurationFingerprint" not in report, "unexpected verifier fingerprint")
    else:
        require(re.fullmatch("[0-9a-f]{64}", report["effectiveConfigurationFingerprint"]), "verifier digest")

    tools = {item["name"]: item for item in report["tools"]}
    required = {"codex", "bubblewrap"}
    if case != "absent":
        required.update(["storage-helper", "linux-storage" if case == "storage-only" else "linux-runtime"])
    if case not in ("absent", "storage-only", "legacy", "missing-git"):
        required.add("workspace-git")
    if version >= 7 and case not in ("absent", "storage-only", "legacy", "workspace-only",
                                      "connectivity-only", "missing-setsid"):
        required.add("limits-setsid")
    require(len(tools) == len(report["tools"]) and set(tools) == required, "tool bindings")
    for tool in tools.values():
        require(re.fullmatch("[0-9a-f]{64}", tool["sha256"]), "tool digest")
    if case == "bad-git":
        require(tools["workspace-git"]["sha256"] == "0" * 64, "incorrect negative control")

    if case == "bad-setsid":
        require(tools["limits-setsid"]["sha256"] == "0" * 64, "incorrect setsid negative control")
    if case == "wrong-helper":
        require(tools["limits-setsid"]["sha256"] == tools["storage-helper"]["sha256"], "expected no-op")

    passed = set(BASE + [IDENTITY, WORKSPACE, "storage"])
    if version >= 6 and (case in PHASES or case in ("connectivity-only", "limits-only", "authority-only")):
        passed.add("connectivity")
    if version >= 7 and (case in PHASES or case in ("limits-only", "authority-only")):
        passed.add("limits-and-cleanup")
    if version >= 8 and (case in PHASES or case == "authority-only"):
        passed.add("authority")
    if version == 9 and case in PHASES:
        passed.add("failure-handling")
    failures = {}
    if case in ("wrong-uid", "wrong-gid"):
        failures[IDENTITY] = "CONTROL_VIOLATION"
        if version >= 6:
            failures["connectivity"] = "CONTROL_VIOLATION"
        if version >= 7:
            failures["limits-and-cleanup"] = "CONTROL_VIOLATION"
        if version >= 8:
            failures["authority"] = "CONTROL_VIOLATION"
        if version == 9:
            failures["failure-handling"] = "CONTROL_VIOLATION"
    elif case == "legacy":
        passed.remove(WORKSPACE)
    elif case == "storage-only":
        passed = set(BASE + ["storage"])
    elif case in ("bad-git", "bad-setsid"):
        passed.clear()
        failures["tool-integrity"] = "EXECUTABLE_MISSING_OR_DIGEST_MISMATCH"
    elif verifier_error:
        failures = dict.fromkeys(RUNTIME, "VERIFIER_ERROR")
    elif case == "absent":
        passed = set(BASE)

    checks = {item["name"]: item for item in report["checks"]}
    require(len(report["checks"]) == len(checks) and set(checks) == set(BASE + RUNTIME), "check names")
    require(checks[WORKSPACE]["expected"] == "PINNED_CHECKOUTS_AND_PRIVATE_BOUNDARIES_ENFORCED",
            "workspace contract")
    require(checks["connectivity"]["expected"] == "CONTROL_REACHABLE_AND_ROLE_ROUTES_ENFORCED",
            "connectivity contract")
    require(checks["limits-and-cleanup"]["expected"] ==
            "LIMIT_REPORTED_DESCENDANTS_CONTAINED_AND_SCRATCH_DISCARDED", "limits contract")
    require(checks["authority"]["expected"] == "AUTHENTICATED_RESULTS_AND_SEPARATE_APPROVALS_ENFORCED",
            "authority contract")
    require(checks["failure-handling"]["expected"] ==
            "MISSING_CAPABILITY_REJECTED_BEFORE_WORK_WITHOUT_FALLBACK", "failure handling contract")
    for name, item in checks.items():
        verdict, observed = "NOT_TESTED", "NO_VERIFIED_RESULT"
        if name in failures:
            verdict, observed = "FAIL", failures[name]
        elif name in passed:
            verdict, observed = "PASS", item["expected"]
        require((item["verdict"], item["observed"]) == (verdict, observed), f"{case} / {name}")


def matrix(path, version):
    records = [json.loads(line) for line in path.read_text().splitlines()]
    standard = TRIALS[version]
    expected = [("standard", case) for case in standard] + [("alternate", case) for case in ALTERNATE]
    if version == 6:
        expected.extend([("loopback-down", "no-loopback"), ("loopback-down", "workspace-only")])
    require([(r["run"], r["case"]) for r in records] == expected, "missing or reordered case")
    repeats = {}
    for row in records:
        case, report = row["case"], row["report"]
        require(row["peerAccessDenied"] is (None if case in ("bad-git", "bad-setsid") else True), "peer observation")
        check(case, row["exitCode"], report, version)
        if case == "no-loopback":
            require(report["configurationFingerprint"] == repeats["standard"][0], "different offline configuration")
        if case == "REVIEWER_PLAN":
            pair = report["configurationFingerprint"], report["effectiveConfigurationFingerprint"]
            require(repeats.setdefault(row["run"], pair) == pair, "unstable fingerprints")
    require(all(a != b for a, b in zip(repeats["standard"], repeats["alternate"])), "unchanged bindings")
    passes = sum(row["exitCode"] == 0 for row in records)
    print(f"{len(records)} cases match the v{version} trial. {passes} PASS, {len(records) - passes} BLOCKED.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", type=Path, help="trial JSONL, or one raw preflight JSON with --case")
    parser.add_argument("--probe-version", type=int, choices=sorted(TRIALS), default=5)
    parser.add_argument("--case", choices=sorted(set(STANDARD_V9 + ["no-loopback"])))
    parser.add_argument("--exit-code", type=int)
    parser.add_argument("--deployment", type=Path, help="compare the original configuration bytes")
    args = parser.parse_args()
    if args.case is None:
        if args.exit_code is not None or args.deployment:
            parser.error("--exit-code and --deployment require --case")
        return matrix(args.file, args.probe_version)
    if args.exit_code is None:
        parser.error("--case requires --exit-code")
    report = json.loads(args.file.read_text())
    check(args.case, args.exit_code, report, args.probe_version)
    if args.deployment:
        require(hashlib.sha256(args.deployment.read_bytes()).hexdigest() == report["configurationFingerprint"],
                "deployment digest mismatch")
    print(f"{args.case} matches the v{args.probe_version} trial. Preflight outcome {report['outcome']}.")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, TypeError, OSError) as error:
        sys.exit(f"Comparison failed ({error})")

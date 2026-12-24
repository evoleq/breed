#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mapfile -t sources < <(find core/src/main/kotlin workflow/src/main/kotlin workflow/src/test/kotlin runner/src/main/kotlin runner/src/test/kotlin bridge/src/main/kotlin bridge/src/test/kotlin -name '*.kt' | sort)
kotlinc "${sources[@]}" -include-runtime -d "$work/breed-tests.jar"
java -cp "$work/breed-tests.jar" org.evoleq.breed.workflow.CooperationTestKt
java -cp "$work/breed-tests.jar" org.evoleq.breed.runner.RunnerTestKt
java -cp "$work/breed-tests.jar" org.evoleq.breed.bridge.PingTestKt

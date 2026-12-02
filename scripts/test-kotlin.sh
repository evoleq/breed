#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mapfile -t sources < <(find core/src/main/kotlin workflow/src/main/kotlin workflow/src/test/kotlin -name '*.kt' | sort)
kotlinc "${sources[@]}" -include-runtime -d "$work/breed-tests.jar"
java -jar "$work/breed-tests.jar"

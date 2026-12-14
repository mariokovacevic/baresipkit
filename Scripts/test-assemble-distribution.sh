#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCRIPT="$ROOT/Scripts/assemble-distribution.sh"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

URL="https://github.com/mariokovacevic/baresipkit/releases/download/v1.0.0/BaresipKitCore.xcframework.zip"
SUM="$(printf 'b%.0s' $(seq 64))"

"$SCRIPT" --out "$WORK/good" --version 1.0.0 --url "$URL" --checksum "$SUM" > /dev/null
"$SCRIPT" --verify "$WORK/good" > /dev/null

expect_failure() {
  local name="$1"
  shift
  rm -rf "$WORK/bad"
  cp -R "$WORK/good" "$WORK/bad"
  "$@"
  if "$SCRIPT" --verify "$WORK/bad" > "$WORK/out.txt" 2>&1; then
    echo "FAIL: $name was accepted" >&2
    exit 1
  fi
  echo "ok: $name is rejected: $(head -1 "$WORK/out.txt")"
}

add_file() { mkdir -p "$(dirname "$WORK/bad/$1")"; echo x > "$WORK/bad/$1"; }

expect_failure "an Android directory" add_file Android/Sample/App.kt
expect_failure "a Core directory" add_file Core/include/baresip_kit.h
expect_failure "an Examples directory" add_file Examples/iOS/App.swift
expect_failure "a Tools directory" add_file Tools/DoorStack/Dockerfile
expect_failure "a Gradle file in a source directory" add_file Apple/Sources/BaresipKit/build.gradle
expect_failure "a Kotlin file in a source directory" add_file Apple/Sources/BaresipKit/Stray.kt
expect_failure "an unexpected top-level file" add_file notes.txt
expect_failure "a symbolic link" ln -s ../../Core "$WORK/bad/Apple/Sources/link"
expect_failure "a header search path into Core" \
  bash -c "sed 's|Apple/Sources/BaresipKitBridge\"|Apple/Sources/BaresipKitBridge\", cSettings: [.headerSearchPath(\\\"../../../Core/include\\\")]|' '$WORK/good/Package.swift' > '$WORK/bad/Package.swift'"
expect_failure "a nested Core directory" add_file Apple/Sources/BaresipKit/Core/x.swift
expect_failure "a test target in the manifest" bash -c "echo '.testTarget(name: \"T\")' >> '$WORK/bad/Package.swift'"
expect_failure "an environment switch in the manifest" bash -c "echo 'ProcessInfo.processInfo.environment[\"BARESIPKIT_LOCAL_CORE\"]' >> '$WORK/bad/Package.swift'"
expect_failure "a missing source directory" rm -rf "$WORK/bad/Apple/Sources/BaresipKitVideo"
expect_failure "a missing license" rm -rf "$WORK/bad/LICENSES"

if "$SCRIPT" --out "$WORK/good" --version 1.0.0 --url "$URL" --checksum "$SUM" > /dev/null 2>&1; then
  echo "FAIL: a non-empty output directory was accepted" >&2
  exit 1
fi
if "$SCRIPT" --out "$WORK/x" --version 1.0.0 --url "http://example.com/a.zip" --checksum "$SUM" > /dev/null 2>&1; then
  echo "FAIL: a URL that is not a GitHub release asset was accepted" >&2
  exit 1
fi
if "$SCRIPT" --out "$WORK/y" --version 1.0.0 --url "$URL" --checksum "XYZ" > /dev/null 2>&1; then
  echo "FAIL: a malformed checksum was accepted" >&2
  exit 1
fi
echo "All distribution checks behave"

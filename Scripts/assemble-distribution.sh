#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

ALLOWLIST=(
  Apple/Sources
  LICENSE
  LICENSES
  THIRD_PARTY_NOTICES.md
  CHANGELOG.md
)
GENERATED=(Package.swift README.md)
LOCAL_CORE_NAME=BaresipKitCore.xcframework
FORBIDDEN_DIRS=(Android Core Examples Tools Docs Scripts .github Gradle gradle)
FORBIDDEN_FILES=('*.kt' '*.kts' '*.gradle' '*.aar' '*.jar' '*.so' 'AndroidManifest.xml' 'gradlew' 'gradlew.bat' 'gradle.properties' 'CMakeLists.txt')

usage() {
  cat >&2 <<'U'
Usage:
  assemble-distribution.sh --out DIR --version X.Y.Z --url URL --checksum SHA256
  assemble-distribution.sh --out DIR --version X.Y.Z --local-core PATH.xcframework
  assemble-distribution.sh --verify DIR [--expect-local-core]

Assembles the Swift distribution package from the files tracked in this repository into the empty
directory DIR, or checks an assembled directory. The first form points Package.swift at the
release asset; the second copies an XCFramework into DIR for a build before a release exists.
U
  exit 2
}

fail() {
  echo "error: $*" >&2
  exit 1
}

verify_tree() {
  local dir="$1" local_core="$2" entry name expected pattern found

  [[ -d "$dir" ]] || fail "$dir is not a directory"
  expected=("${ALLOWLIST[@]%%/*}" "${GENERATED[@]}")
  if [[ "$local_core" == yes ]]; then
    expected+=("$LOCAL_CORE_NAME")
  fi
  while IFS= read -r -d '' entry; do
    name="${entry#"$dir"/}"
    found=no
    for pattern in "${expected[@]}"; do
      if [[ "$name" == "$pattern" ]]; then found=yes; fi
    done
    [[ "$found" == yes ]] || fail "unexpected top-level entry '$name'"
  done < <(find "$dir" -mindepth 1 -maxdepth 1 -print0)
  for pattern in "${expected[@]}"; do
    [[ -e "$dir/$pattern" ]] || fail "missing '$pattern'"
  done

  found="$(find "$dir" -type l -print | head -5 || true)"
  [[ -z "$found" ]] || fail "symbolic links are not allowed: $found"

  for name in "${FORBIDDEN_DIRS[@]}"; do
    found="$(find "$dir" -type d -name "$name" -not -path "$dir/$LOCAL_CORE_NAME/*" -print | head -5 || true)"
    [[ -z "$found" ]] || fail "forbidden directory: $found"
  done
  for name in "${FORBIDDEN_FILES[@]}"; do
    found="$(find "$dir" -type f -name "$name" -not -path "$dir/$LOCAL_CORE_NAME/*" -print | head -5 || true)"
    [[ -z "$found" ]] || fail "forbidden file: $found"
  done

  found="$(grep -rnE '\.\./|Core/(Build|include|src)|Android/' "$dir/Apple/Sources" "$dir/Package.swift" | head -5 || true)"
  [[ -z "$found" ]] || fail "a source or the manifest refers to a file outside the package: $found"

  for pattern in testTarget BARESIPKIT_LOCAL_CORE ProcessInfo 'Apple/Tests'; do
    ! grep -q "$pattern" "$dir/Package.swift" || fail "Package.swift contains '$pattern'"
  done
  if [[ "$local_core" == yes ]]; then
    grep -q "path: \"$LOCAL_CORE_NAME\"" "$dir/Package.swift" || fail "Package.swift does not use $LOCAL_CORE_NAME"
  else
    grep -Eq 'url: "https://github\.com/[^"]+/releases/download/[^"]+\.zip", checksum: "[0-9a-f]{64}"' "$dir/Package.swift" \
      || fail "Package.swift has no release URL and checksum for the binary target"
  fi
  while IFS= read -r name; do
    [[ -d "$dir/$name" ]] || fail "Package.swift names the path '$name', which is not in the package"
  done < <(sed -n 's/.*path: "\(Apple\/[^"]*\)".*/\1/p' "$dir/Package.swift")
  for name in "$dir"/Apple/Sources/*/; do
    [[ -n "$(find "$name" -type f -print -quit)" ]] || fail "$name is empty"
  done
}

check_template_in_sync() {
  local template="$ROOT/Apple/Distribution/Package.swift.in" want got
  want="$(sed -n '/^let package = Package(/,$p' "$ROOT/Package.swift" \
    | awk '/^        \.testTarget\(/ { skip = 1 } !skip { print } skip && /^        \),$/ { skip = 0 }')"
  got="$(sed -n '/^let package = Package(/,$p' "$template")"
  [[ "$want" == "$got" ]] || fail "Apple/Distribution/Package.swift.in differs from Package.swift beyond the core target and the test target; update the template"
}

OUT="" VERSION="" URL="" CHECKSUM="" LOCAL_CORE="" VERIFY="" EXPECT_LOCAL=no
while [[ $# -gt 0 ]]; do
  case "$1" in
    --out | --version | --url | --checksum | --local-core | --verify) [[ $# -ge 2 ]] || usage ;;
  esac
  case "$1" in
    --out) OUT="${2:-}"; shift 2 ;;
    --version) VERSION="${2:-}"; shift 2 ;;
    --url) URL="${2:-}"; shift 2 ;;
    --checksum) CHECKSUM="${2:-}"; shift 2 ;;
    --local-core) LOCAL_CORE="${2:-}"; shift 2 ;;
    --expect-local-core) EXPECT_LOCAL=yes; shift ;;
    --verify) VERIFY="${2:-}"; shift 2 ;;
    *) usage ;;
  esac
done

if [[ -n "$VERIFY" ]]; then
  verify_tree "$VERIFY" "$EXPECT_LOCAL"
  echo "$VERIFY is a clean distribution package"
  exit 0
fi

[[ -n "$OUT" && -n "$VERSION" ]] || usage
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || fail "the version must look like 1.2.3 or 1.2.3-rc.1"
if [[ -n "$LOCAL_CORE" ]]; then
  [[ -z "$URL$CHECKSUM" ]] || usage
  [[ -d "$LOCAL_CORE" ]] || fail "$LOCAL_CORE is not a directory"
  LOCAL_CORE="$(cd "$LOCAL_CORE" && pwd)"
else
  [[ "$URL" =~ ^https://github\.com/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+/releases/download/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+\.zip$ ]] || fail "the URL must be a GitHub release asset ending in .zip"
  [[ "$CHECKSUM" =~ ^[0-9a-f]{64}$ ]] || fail "the checksum must be 64 lowercase hex digits"
fi

mkdir -p "$OUT"
[[ -z "$(ls -A "$OUT")" ]] || fail "$OUT is not empty"
OUT="$(cd "$OUT" && pwd)"

cd "$ROOT"
check_template_in_sync
for entry in "${ALLOWLIST[@]}" Apple/Distribution/Package.swift.in Apple/Distribution/README.md.in; do
  [[ -e "$entry" ]] || fail "$entry does not exist"
done
git ls-files -z -- "${ALLOWLIST[@]}" | tar --null -T - -cf - | tar -xf - -C "$OUT"

if [[ -n "$LOCAL_CORE" ]]; then
  cp -R "$LOCAL_CORE" "$OUT/$LOCAL_CORE_NAME"
  CORE_TARGET=".binaryTarget(name: \"BaresipKitCore\", path: \"$LOCAL_CORE_NAME\")"
else
  CORE_TARGET=".binaryTarget(name: \"BaresipKitCore\", url: \"$URL\", checksum: \"$CHECKSUM\")"
fi

CORE_TARGET="$CORE_TARGET" python3 - "$ROOT/Apple/Distribution/Package.swift.in" "$OUT/Package.swift" <<'P'
import os, sys
text = open(sys.argv[1]).read().replace("@CORE_TARGET@", os.environ["CORE_TARGET"])
open(sys.argv[2], "w").write(text)
P
sed "s/@VERSION@/$VERSION/g" Apple/Distribution/README.md.in > "$OUT/README.md"

verify_tree "$OUT" "$([[ -n "$LOCAL_CORE" ]] && echo yes || echo no)"
echo "Assembled the distribution package for $VERSION in $OUT"

#!/usr/bin/env bash
# Run manually from a clean checkout in a pinned Android build environment.
set -euo pipefail
tag=${1:-v0.1.0}
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
export SOURCE_DATE_EPOCH=$(git log -1 --format=%ct)
for n in 1 2; do
  git archive HEAD > "$out/source.tar"
  mkdir "$out/$n"
  tar -xf "$out/source.tar" -C "$out/$n"
  (cd "$out/$n" && bash scripts/build.sh "$tag")
done
diff -u "$out/1/unsigned/SHA256SUMS" "$out/2/unsigned/SHA256SUMS"

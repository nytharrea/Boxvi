#!/usr/bin/env bash
set -euo pipefail
tag=${1:-v0.1.0}
[[ "$tag" =~ ^v(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$ ]]
code=$(( BASH_REMATCH[1]*1000000 + BASH_REMATCH[2]*1000 + BASH_REMATCH[3] ))
((code>0 && code<=2100000000))
bash scripts/native.sh
bash gradlew --no-daemon --dependency-verification strict :mobile:releaseInventory :tv:releaseInventory :mobile:assembleRelease :tv:assembleRelease -PboxName="${tag#v}" -PboxCode="$code"
mkdir -p unsigned
for target in mobile tv; do
    package=app.boxvi.android
    if [[ "$target" == tv ]]; then package+=.tv; fi
    cp "$target/build/outputs/apk/release/$target-release-unsigned.apk" "unsigned/$target.apk"
    python3 scripts/check.py "unsigned/$target.apk" "$package" "${tag#v}" "$code"
done
python3 scripts/sbom.py "$tag"
(cd unsigned && sha256sum mobile.apk tv.apk SBOM.json > SHA256SUMS)

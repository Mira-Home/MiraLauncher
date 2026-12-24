#!/bin/bash
# same-key.sh <tag>: fails unless the APK in apk/ is signed with the same key as the one released as <tag>. Otherwise phones would
# refuse to update from one to the other.
set -euo pipefail
signer=$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner
# "Signer #1 certificate …" up to build tools 36, "V2 Signer: certificate …" since 37
key() { "$signer" verify --print-certs "$1" | sed -n 's/^.*[Ss]igner.* certificate SHA-256 digest: //p' | sort -u; }
old=$(mktemp)
asset=$(gh api "repos/$GITHUB_REPOSITORY/releases/tags/$1" --jq '[.assets[]|select(.name|endswith(".apk"))][0].id')
gh api -H "Accept: application/octet-stream" "repos/$GITHUB_REPOSITORY/releases/assets/$asset" > "$old"
new=$(key apk/*.apk)
if [ -z "$new" ]; then echo "::error::Cannot tell which key this APK is signed with"; exit 1; fi
if [ "$new" != "$(key "$old")" ]; then echo "::error::This APK is signed with another key than $1, so it could not update it"; exit 1; fi

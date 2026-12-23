#!/bin/bash
# same-key.sh <tag>: fails unless the APK in apk/ is signed with the same key as the one released as <tag>. Otherwise phones would
# refuse to update from one to the other.
set -euo pipefail
signer=$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner
key() { "$signer" verify --print-certs "$1" 2>/dev/null | sed -n 's/^Signer #1 certificate SHA-256 digest: //p'; }
old=$(mktemp -d); gh release download "$1" --repo "$GITHUB_REPOSITORY" --pattern '*.apk' --dir "$old"
new=$(key apk/*.apk); [ -n "$new" ]
if [ "$new" != "$(key "$old"/*.apk)" ]; then echo "::error::This APK is signed with another key than $1, so it could not update it"; exit 1; fi

#!/bin/bash
# Chooses the Android versions to test on. For a push to main it also looks for a run that has tested this very commit on all of them:
# its APK can then be published as it is. Prints android=… and run=… (empty if there is none) for GITHUB_OUTPUT.
set -eu
# Android 11 (30) comes back with the next change: its freezes are being looked into.
all='["26","27","28","29","31","32","33","34","35","36","37.0"]'
# Other pushes get the oldest, a middle and the newest, to be done sooner, unless the commit is meant to be published.
some='["26","33","37.0"]'
case "$GITHUB_REF_TYPE:$GITHUB_REF:$GITHUB_EVENT_NAME:${MESSAGE:-}" in
  tag:*|*:refs/heads/main:*|*:workflow_dispatch:*|*:push:*"[release]"*) android=$all ;;
  *) android=$some ;;
esac
run=
if [ "$GITHUB_REF" = refs/heads/main ] && [ "$GITHUB_EVENT_NAME" = push ] && [ "${SIGNED:-}" = true ]; then
  runs=repos/$GITHUB_REPOSITORY/actions/runs
  # Only pushes to this repository count, not pull requests from elsewhere.
  for i in $(gh api "$runs?head_sha=$GITHUB_SHA&event=push&status=success" --jq ".workflow_runs[]|select(.path==\".github/workflows/build.yml\" and .head_repository.full_name==\"$GITHUB_REPOSITORY\")|.id"); do
    passed=$(gh api "$runs/$i/jobs?per_page=100" --jq '[.jobs[]|select(.conclusion=="success").name]')
    apk=$(gh api "$runs/$i/artifacts?name=mira-launcher-apk" --jq '[.artifacts[]|select(.expired|not)]|length')
    if [ "$apk" -gt 0 ] && jq -en --argjson passed "$passed" --argjson all "$all" '[$all[]|"Android API "+.] - $passed == []' > /dev/null; then run=$i; break; fi
  done
fi
echo "android=$android"; echo "run=$run"

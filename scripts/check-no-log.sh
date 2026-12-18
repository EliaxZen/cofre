#!/usr/bin/env bash
# Fails if app/src/main uses android.util.Log, Log.x( or println(.
set -u
cd "$(dirname "$0")/.."
[ -d app/src/main ] || { echo "FAIL: app/src/main not found" >&2; exit 1; }
if grep -rnE 'android\.util\.Log|\bLog\.[dviwe]\(|println\(' app/src/main; then
  echo "FAIL: logging calls found in app/src/main" >&2; exit 1
fi
echo "check-no-log OK"

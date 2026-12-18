#!/usr/bin/env bash
# Fails if the release APK requests INTERNET or exports any component besides
# MainActivity and ProfileInstallReceiver.
set -euo pipefail
apk="${1:?usage: check-apk.sh <apk>}"
aapt2="${AAPT2:-}"
if [ -z "$aapt2" ]; then
  if command -v aapt2 >/dev/null 2>&1; then aapt2=aapt2
  else aapt2="$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"/build-tools/*/aapt2* 2>/dev/null | sort -V | tail -n1)"; fi
fi
[ -n "$aapt2" ] || { echo "aapt2 not found (set AAPT2 or ANDROID_HOME)" >&2; exit 2; }

fail=0
perms="$("$aapt2" dump permissions "$apk")"  # capture first: fail closed if aapt2 errors
if grep -q 'android.permission.INTERNET' <<<"$perms"; then
  echo "FAIL: APK requests android.permission.INTERNET" >&2; fail=1
fi

tree="$("$aapt2" dump xmltree --file AndroidManifest.xml "$apk")"
[ -n "$tree" ] || { echo "FAIL: empty manifest dump" >&2; exit 1; }
bad="$(awk '
  function flush() { if (cur != "" && isexp == "true" && name !~ /(^|\.)MainActivity$/ && name != "androidx.profileinstaller.ProfileInstallReceiver") print cur " " name; cur=""; name=""; isexp="" }
  /^ *E: / { flush(); if ($2 ~ /^(activity|activity-alias|service|receiver|provider)$/) cur=$2; next }
  cur != "" && /:name\(/     { match($0, /="[^"]*"/); name=substr($0, RSTART+2, RLENGTH-3) }
  cur != "" && /:exported\(/ { isexp = ($0 ~ /=true$/ || $0 ~ /=\(type 0x12\)0xffffffff/) ? "true" : "false" }
  END { flush() }' <<<"$tree")"
if [ -n "$bad" ]; then
  echo "FAIL: unexpected exported components:" >&2; echo "$bad" >&2; fail=1
fi
[ "$fail" -eq 0 ] && echo "check-apk OK: $apk"
exit "$fail"

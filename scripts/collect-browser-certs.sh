#!/usr/bin/env bash
# Usage: scripts/collect-browser-certs.sh <pkg>... > app/src/main/assets/browsers.json
# Reads each installed browser's signing certs from the connected device (adb + apksigner).
# The pulled APK is untrusted data: it is only read by apksigner, never executed.
set -euo pipefail
[ "$#" -ge 1 ] || { echo "usage: $0 <pkg>..." >&2; exit 2; }
export MSYS_NO_PATHCONV=1
ADB=${ADB:-adb}
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$SDK" ] || { echo "ANDROID_HOME not set" >&2; exit 2; }
SIGNER=$(ls "$SDK"/build-tools/*/apksigner "$SDK"/build-tools/*/apksigner.bat 2>/dev/null | sort -V | tail -n1 || true)
[ -n "$SIGNER" ] || { echo "apksigner not found under $SDK/build-tools" >&2; exit 2; }
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

label() {
  case "$1" in
    com.android.chrome) echo Chrome ;;
    org.mozilla.firefox) echo Firefox ;;
    com.brave.browser) echo Brave ;;
    com.microsoft.emmx) echo Edge ;;
    com.sec.android.app.sbrowser) echo "Samsung Internet" ;;
    com.mi.globalbrowser) echo "Mi Browser" ;;
    com.android.browser) echo Browser ;;
    com.duckduckgo.mobile.android) echo DuckDuckGo ;;
    *) echo "$1" ;;
  esac
}

sdk=$("$ADB" shell getprop ro.build.version.sdk | tr -d '\r')
case "$sdk" in ''|*[!0-9]*) echo "bad ro.build.version.sdk: '$sdk'" >&2; exit 1 ;; esac
device=$("$ADB" shell getprop ro.product.marketname | tr -d '\r')
[ -n "$device" ] || device=$("$ADB" shell getprop ro.product.model | tr -d '\r')
printf '{"collectedAt":"%s","device":"%s","browsers":[' "$(date -u +%F)" "$device"
sep=""
for pkg in "$@"; do
  # base.apk is the one carrying the signature; splits share it.
  remote=$("$ADB" shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p' | grep '/base\.apk$' | head -n1)
  [ -n "$remote" ] || { echo "not installed or no base.apk: $pkg" >&2; exit 1; }
  dir="$WORK/$pkg"
  mkdir "$dir"
  apk="$dir/base.apk"
  command -v cygpath >/dev/null && apk=$(cygpath -m "$apk") # native adb/apksigner on Windows need a Windows path
  "$ADB" pull "$remote" "$apk" >&2
  # Effective set = signers of the highest scheme that applies to the device SDK; schemes are never
  # mixed and "Source Stamp" certs are not signers. Prefixes seen: "Signer #1", "V2 Signer #1", "V3.0 Signer",
  # "V3.1 Signer (minSdkVersion=N, ...)". shortcut: a v3.x block without minSdkVersion is assumed to apply.
  rows=$("$SIGNER" verify --print-certs -v "$apk" | tr -d '\r' | grep 'certificate SHA-256 digest:' |
    while IFS= read -r line; do
      head=${line%%certificate SHA-256 digest:*}
      case "$head" in "Source Stamp"*) continue ;; esac
      min=$(printf '%s' "$head" | sed -n 's/.*minSdkVersion=\([0-9]*\).*/\1/p')
      [ -z "$min" ] || [ "$min" -le "$sdk" ] || continue
      max=$(printf '%s' "$head" | sed -n 's/.*maxSdkVersion=\([0-9]*\).*/\1/p')
      [ -z "$max" ] || [ "$max" -ge "$sdk" ] || continue
      case "$head" in
        V3.2*) rank=6 ;; V3.1*) rank=5 ;; V3*) rank=4 ;; V2*) rank=3 ;;
        "Signer ("*) rank=2 ;; *) rank=1 ;; # "Signer #N" is v1, below a range-tagged block
      esac
      hex=$(printf '%s' "$line" | sed -n 's/.*digest: *\([0-9a-fA-F]\{64\}\).*/\1/p' | tr 'A-F' 'a-f')
      echo "$rank ${min:--}-${max:--} $hex"
    done | sort -k1,1nr -k2,2 -k3,3 -u)
  top=$(printf '%s\n' "$rows" | head -n1 | cut -d' ' -f1)
  top_rows=$(printf '%s\n' "$rows" | sed -n "s/^$top //p")
  [ "$(printf '%s\n' "$top_rows" | cut -d' ' -f1 | sort -u | wc -l)" -le 1 ] ||
    { echo "several SDK-range blocks apply to $pkg at sdk $sdk; refusing to mix" >&2; exit 1; }
  hashes=$(printf '%s\n' "$top_rows" | cut -d' ' -f2)
  [ -n "$hashes" ] || { echo "no signer digest found for $pkg" >&2; exit 1; }
  version=$("$ADB" shell dumpsys package "$pkg" | tr -d '\r' | sed -n "/^ *Package \[$pkg\]/,\$p" | sed -n 's/^ *versionName=//p' | head -n1)
  json=$(printf '%s\n' "$hashes" | sed 's/.*/"&"/' | paste -sd, -)
  printf '%s{"pkg":"%s","label":"%s","versionName":"%s","sha256":[%s]}' \
    "$sep" "$pkg" "$(label "$pkg")" "$version" "$json"
  sep=","
done
printf ']}\n'

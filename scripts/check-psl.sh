#!/usr/bin/env bash
# Fails if the PSL asset differs from its .sha256 or is older than 180 days.
set -u
cd "$(dirname "$0")/../app/src/main/assets" || exit 1
fail() { echo "FAIL: $1" >&2; exit 1; }
[ -f public_suffix_list.dat ] || fail "public_suffix_list.dat not found"
sha256sum -c --status public_suffix_list.dat.sha256 || fail "sha256 mismatch (run scripts/update-psl.sh)"
v=$(sed -n 's|^// VERSION: \([0-9]\{4\}-[0-9]\{2\}-[0-9]\{2\}\).*|\1|p' public_suffix_list.dat | head -n1)
[ -n "$v" ] || fail "// VERSION: line not found"
then=$(date -u -d "$v" +%s) || fail "bad VERSION date: $v"
age=$(( ( $(date -u +%s) - then ) / 86400 ))
[ "$age" -le 180 ] || fail "PSL is $age days old (max 180); run scripts/update-psl.sh"
echo "check-psl OK: $v ($age days)"

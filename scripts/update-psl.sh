#!/usr/bin/env bash
# Downloads the Public Suffix List into app assets and records its sha256.
set -euo pipefail
cd "$(dirname "$0")/../app/src/main/assets"
curl -fsSL https://publicsuffix.org/list/public_suffix_list.dat -o public_suffix_list.dat
grep -q "Mozilla Public" public_suffix_list.dat
[ "$(grep -c '===BEGIN ICANN DOMAINS===' public_suffix_list.dat)" = 1 ]
[ "$(grep -c '===BEGIN PRIVATE DOMAINS===' public_suffix_list.dat)" = 1 ]
sha256sum public_suffix_list.dat > public_suffix_list.dat.sha256
echo "update-psl OK: $(grep -m1 '^// VERSION:' public_suffix_list.dat)"

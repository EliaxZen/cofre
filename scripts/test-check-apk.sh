#!/usr/bin/env bash
# Tests check-exported.awk and check-apk.sh against fixtures (no aapt2/APK needed).
set -u
d="$(cd "$(dirname "$0")" && pwd)"
t="$d/testdata"
fails=0
ok() { echo "ok   $1"; }
bad() { echo "FAIL $1" >&2; fails=$((fails + 1)); }

for f in tree-v1-ok tree-v2-ok; do
  out="$(awk -f "$d/check-exported.awk" <"$t/$f.txt")"
  [ -z "$out" ] && ok "$f" || bad "$f: expected no output, got: $out"
done
# fixture -> component that must be reported
while read -r f want; do
  out="$(awk -f "$d/check-exported.awk" <"$t/$f.txt")"
  [[ "$out" == *"$want"* ]] && ok "$f" || bad "$f: expected '$want', got: '$out'"
done <<'CASES'
tree-service-no-permission service io.github.eliaxzen.cofre.autofill.CofreAutofillService
tree-service-wrong-permission service io.github.eliaxzen.cofre.autofill.CofreAutofillService
tree-service-wrong-name service io.github.eliaxzen.cofre.autofill.OtherService
tree-extra-exported-receiver receiver extra.Receiver
tree-foo-mainactivity activity foo.MainActivity
tree-auth-activity-exported activity io.github.eliaxzen.cofre.autofill.AutofillAuthActivity
tree-wrong-type-same-name receiver io.github.eliaxzen.cofre.autofill.CofreAutofillService
CASES

# check-apk.sh end to end with a stub aapt2 serving the fixtures
stub="$(mktemp)"; trap 'rm -f "$stub"' EXIT
cat >"$stub" <<STUB
#!/usr/bin/env bash
if [ "\$2" = permissions ]; then cat "\$PERMS"; else cat "\$TREE"; fi
STUB
chmod +x "$stub"
run() { AAPT2="$stub" PERMS="$1" TREE="$2" "$d/check-apk.sh" fake.apk >/dev/null 2>&1; }
: >"$t/../.empty-perms"; empty="$t/../.empty-perms"
run "$empty" "$t/tree-v2-ok.txt" && ok "check-apk v2-ok passes" || bad "check-apk v2-ok should pass"
run "$t/perms-internet.txt" "$t/tree-v2-ok.txt" && bad "check-apk INTERNET should fail" || ok "check-apk INTERNET fails"
run "$empty" "$t/tree-service-no-permission.txt" && bad "check-apk no-permission should fail" || ok "check-apk no-permission fails"
rm -f "$empty"

[ "$fails" -eq 0 ] && echo "PASS" || { echo "$fails failure(s)" >&2; exit 1; }

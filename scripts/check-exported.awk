# Reads `aapt2 dump xmltree` on stdin; prints "<type> <name>" per exported component not allowed.
# Allowed (full name + type, and for the service the permission): MainActivity, ProfileInstallReceiver,
# CofreAutofillService with android:permission=BIND_AUTOFILL_SERVICE. POSIX awk (mawk/gawk).
# Fail closed: a component with an intent-filter and no android:exported, or an unrecognised
# exported value, counts as exported. Exit 1 if the launcher MainActivity is not seen exported
# (unexpected/garbage aapt2 output).
function val(   v) { match($0, /="[^"]*"/); v = substr($0, RSTART + 2, RLENGTH - 3); return v }
function flush(   key, ok) {
  if (cur != "" && (isexp == "true" || isexp == "unknown" || (isexp == "" && hasif))) {
    key = cur " " name
    ok = (key == "activity io.github.eliaxzen.cofre.MainActivity" || key == "receiver androidx.profileinstaller.ProfileInstallReceiver")
    if (key == "activity io.github.eliaxzen.cofre.MainActivity") sawmain = 1
    if (key == "service io.github.eliaxzen.cofre.autofill.CofreAutofillService" && perm == "android.permission.BIND_AUTOFILL_SERVICE") ok = 1
    if (!ok) print key
  }
  cur = ""; name = ""; isexp = ""; perm = ""; hasif = 0
}
/^ *E: / { if (cur != "" && $2 == "intent-filter") hasif = 1; flush(); if ($2 ~ /^(activity|activity-alias|service|receiver|provider)$/) cur = $2; next }
cur != "" && /android:name\(/       { name = val() }
cur != "" && /android:permission\(/ { perm = val() }
cur != "" && /android:exported\(/   { isexp = ($0 ~ /=true$/ || $0 ~ /=\(type 0x12\)0xffffffff$/) ? "true" : (($0 ~ /=false$/ || $0 ~ /=\(type 0x12\)0x0$/) ? "false" : "unknown") }
END {
  flush()
  if (!sawmain) { print "unexpected aapt2 output: exported MainActivity not found" > "/dev/stderr"; exit 1 }
}

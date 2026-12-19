# Reads `aapt2 dump xmltree` on stdin; prints "<type> <name>" per exported component not allowed.
# Allowed (full name + type, and for the service the permission): MainActivity, ProfileInstallReceiver,
# CofreAutofillService with android:permission=BIND_AUTOFILL_SERVICE. POSIX awk (mawk/gawk).
function val(   v) { match($0, /="[^"]*"/); v = substr($0, RSTART + 2, RLENGTH - 3); return v }
function flush(   key, ok) {
  if (cur != "" && isexp == "true") {
    key = cur " " name
    ok = (key == "activity io.github.eliaxzen.cofre.MainActivity" || key == "receiver androidx.profileinstaller.ProfileInstallReceiver")
    if (key == "service io.github.eliaxzen.cofre.autofill.CofreAutofillService" && perm == "android.permission.BIND_AUTOFILL_SERVICE") ok = 1
    if (!ok) print key
  }
  cur = ""; name = ""; isexp = ""; perm = ""
}
/^ *E: / { flush(); if ($2 ~ /^(activity|activity-alias|service|receiver|provider)$/) cur = $2; next }
cur != "" && /android:name\(/       { name = val() }
cur != "" && /android:permission\(/ { perm = val() }
cur != "" && /android:exported\(/   { isexp = ($0 ~ /=true$/ || $0 ~ /=\(type 0x12\)0xffffffff/) ? "true" : "false" }
END { flush() }

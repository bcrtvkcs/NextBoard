# The pointers in the clip editor: one below the cursor after a tap, pulled along the line and into the next, then a held word with one at each end, the second pulled down. Look at the pictures: g2 the pointer, g3 it is further, g4 a word, g5 more of it. Then that is cut by the button in the bar: "after Cut" in try.log is shorter. It does go into the phone's clipboard, so this is only done with NB_CUT=1.
Y="/data/data/com.termux/files/usr/bin/python3 $H/test/clips.py"
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; $Y gone; end' EXIT
$Y gone; $Y put lines
field --ei type 1; shown || field --ei type 1; shown || field --ei type 1; shown || exit 4
# only of the keyboard: what is in the dump of the phone's own screen is nobody's business
box() { uiautomator dump --windows /data/local/tmp/nbu.xml >/dev/null 2>&1; tr '>' '\n' < /data/local/tmp/nbu.xml | grep "package=\"$G" | grep -E "text=\"$1" | tail -1 | grep -o "$2=\"[^\"]*\""; rm -f /data/local/tmp/nbu.xml; }
press "Computer keys" 0.8; press Clipboard 0.8
set -- $(box "NBTEST lines" bounds | tr -c '0-9\n' ' '); hold $((($1 + $3) / 2)) $((($2 + $4) / 2)) card 0.6; press Edit 1.2
set -- $(box "NBTEST lines" bounds | tr -c '0-9\n' ' '); X=$(($1 + 50)); T=$2; d=$(where Delete); [ -n "$d" ] || exit 5; shot
line() { input -d $D tap $X $((T + 24 + 58 * $1)); sleep 0.6; }
input -d $D tap $((X + 200)) $((T + 82)); sleep 0.5; shot
input -d $D swipe $((X + 200)) $((T + 150)) $((X + 420)) $((T + 208)) 700; sleep 0.3; shot
input -d $D swipe $((X + 60)) $((T + 82)) $((X + 60)) $((T + 82)) 800; sleep 0.4; shot
input -d $D swipe $((X + 190)) $((T + 150)) $((X + 260)) $((T + 266)) 700; sleep 0.3; shot; shown || exit 4
[ -z "$NB_CUT" ] || { press Cut 0.6; log -t nbfield "after Cut $(box "NBTEST lines" text | tr '\n' '/' | cut -c1-120)"; shot; }

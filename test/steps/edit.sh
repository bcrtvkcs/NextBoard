# A clip in the editor, tapped and deleted in as it is done by hand: the cursor to the start of a line, backspace, three more, held, then letters. Needs an English layout. Good: "hi" is in the second
# picture and "held up 0 times" at the end of try.log, counted from 300 ms. Until 1.0.5 each of these waited for half a second to a whole one.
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
dumpsys gfxinfo $G reset >/dev/null; line 2; tap $d backspace 0.5; line 4; for i in 1 2 3; do tap $d backspace 0.1; done
input -d $D swipe $d $d 1200; sleep 0.6; tap 648 1665 h 0.3; tap 810 1540 i 0.8; shot; shown || exit 4
log -t nbfield "field $(box "NBTEST lines" text | tr '\n' '/' | tail -c 200)"
log -t nbfield "held up $(dumpsys gfxinfo $G | grep -m1 HISTOGRAM | tr ' ' '\n' | awk -F'ms=' '$1 >= 300 { n += $2 } END { print n + 0 }') times"

#!/system/bin/sh
# As root: does the panel come when Android starts Gboard before the first unlock? In a user of its own with a PIN, made here and always removed; the phone's own user is left alone.
# The panel under test is out/deck.dex, the one of the module is put back at the end.
H=$(cd "$(dirname "$0")/.." && pwd); G=com.google.android.inputmethod.latin; M=/data/adb/modules/nextboard/deck.dex; PIN=4827; U=; L=/data/local/tmp/nblock.log
[ $(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo) -ge 900 ] || { echo "not enough memory"; exit 1; }
trap '[ -z "$R" ] || kill $R; rm -f $L; [ ! -f $M.was ] || mv $M.was $M; [ -z "$U" ] || { am stop-user -w -f $U >/dev/null 2>&1; pm remove-user $U >/dev/null; }' EXIT; trap 'exit 1' TERM INT HUP
is() { [ "$2" = "$3" ] && echo "good $1" || echo "BAD  $1: [$2] and not [$3]"; }
state() { am get-started-user-state $U 2>/dev/null; }
pid() { ps -A -o USER,PID,NAME | awk -v g=$G -v u="^u${U}_" '$1~u && $3==g{print $2}'; }
said() { grep -E " ${U}10[0-9]{3} " $L | grep -c "$1"; }
use() { cmd deviceidle tempwhitelist -u $U -d 60000 $G >/dev/null 2>&1; for i in 1 2 3; do case $(am startservice --user $U -n $G/com.android.inputmethod.latin.LatinIME 2>&1) in *Error*) sleep 1;; *) break;; esac; done; sleep 4; }
cp -p $M $M.was && cat $H/out/deck.dex > $M || exit 1
U=$(pm create-user nb-lock-test | sed -n 's/.*created user id //p'); case $U in ''|0) U=; echo "no user"; exit 1;; esac
pm install-existing --user $U $G >/dev/null; locksettings set-pin --user $U $PIN >/dev/null
# its storage is open from when it was made to its first stop, and only closed when it stays stopped for a moment
am start-user -w $U >/dev/null; am stop-user -w -f $U; sleep 4; am start-user $U >/dev/null; sleep 2
# written as it comes: Android's own log can have forgotten it seconds later
logcat -v uid -T 1 -s nextboard > $L & R=$!
content query --user $U --uri content://$G.androidx-startup >/dev/null 2>&1; use
A=$(pid); is "it runs while the phone is locked" "$(state) ${A:+runs}" "RUNNING_LOCKED runs"; is "nothing goes wrong then, and no panel yet" "$(said Exception) $(said 'in, build')" "0 0"
locksettings verify --old $PIN --user $U >/dev/null; sleep 4; is "it ended itself" "$(said 'once more')" 1; use
B=$(pid); is "after the unlock it is a new one with the panel" "$(state) $([ -n "$B" ] && [ "$A" != "$B" ] && echo new) $(said 'in, build')" "RUNNING_UNLOCKED new 1"
is "and says so to the root half" "$(cat /data/user/$U/$G/files/nextboard.in)" "$B $(settings get global boot_count)"
use; is "and that one stays" "$(pid) $(said 'once more')" "$B 1"; is "without an error" "$(grep -E " ${U}10[0-9]{3} " $L | grep -c " E nextboard")" 0

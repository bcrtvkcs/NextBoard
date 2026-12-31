#!/system/bin/sh
# As root: gboard.sh <folder> <steps file>. The same unseen screen, with the real Gboard: no keyboard is swapped, but it leaves the real screen while this runs.
# Waits for a moment without touches, nine tries at most.
O=$1; H=$(cd "$(dirname "$0")/.." && pwd); K="sh $H/tools/screen.sh"; P=dev.nextboard.test; F=/data/local/tmp/nbg
# two at once would take each other's copy of the user's settings
L=/data/local/tmp/nb.run; [ -f $L ] && kill -0 $(cat $L) 2>/dev/null && { echo "another run is going"; exit 2; }; echo $$ > $L
PAD=$(for e in /dev/input/event*; do getevent -p $e 2>/dev/null | grep -q " 0035 " && echo $e; done | head -1)
still() { [ -z "$(timeout ${NB_QUIET:-4} getevent -q -c 1 $PAD 2>/dev/null)" ] && ! dumpsys input_method | grep -q mInputShown=true; }
i=0; until still; do i=$((i+1)); [ $i -gt 9 ] && { echo busy; exit 2; }; sleep 2; done
cp $H/out/test.apk /data/local/tmp/nbtest.apk; pm install -r /data/local/tmp/nbtest.apk >/dev/null || exit 1; rm /data/local/tmp/nbtest.apk
M=/data/adb/modules/nextboard/deck.dex; G=com.google.android.inputmethod.latin
# a run that was cut off left the user's settings here, and the steps would write over them
W=/data/data/$G/files/nextboard.conf; [ -f $W.was ] && mv $W.was $W
# whom Fix it asks, the keys and the versions of texts are the user's own: a step that needs them puts them away, all or none, and they always come back. By links, so nothing is copied and nothing can be half
D0=/data/data/$G/files; A0=$D0/nextboard.own
own_back() { [ -d $A0 ] || return 0; rm -f $D0/nextboard.ai* $D0/nextboard.key* $D0/nextboard.versions; for f in $A0/*; do [ ! -f $f ] || ln -f $f $D0/ || return 1; done; rm -rf $A0; }
own_away() {
  own_back || exit 1; rm -rf $A0.new; mkdir $A0.new || exit 1
  for f in $D0/nextboard.ai* $D0/nextboard.key* $D0/nextboard.versions; do [ ! -f $f ] || ln $f $A0.new/ || exit 1; done
  mv $A0.new $A0 && rm -f $D0/nextboard.ai* $D0/nextboard.key* $D0/nextboard.versions
}
own_back
T0=$(date '+%m-%d %H:%M:%S.000')
# a new panel: only Gboard starts again
if ! cmp -s $H/out/deck.dex $M; then
  cp $M $O/old.dex; cat $H/out/deck.dex > $M; kill $(pidof $G); i=0
  until logcat -d -T "$T0" -s nextboard:I | grep -q "in, build"; do i=$((i+1)); [ $i -gt 12 ] && { echo "the new panel did not start"; cat $O/old.dex > $M; kill $(pidof $G); exit 3; }; sleep 0.5; done
fi
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; end' EXIT; trap 'exit 1' TERM INT HUP
$K start </dev/null 2>/dev/null; D=$(sed -n 's/^display //p' /data/local/tmp/nbt/log)
end() {
  own_back
  logcat -d -v raw -T "$T0" -s nbfield:I > $O/try.log; logcat -d -T "$T0" -s nextboard:V AndroidRuntime:E Choreographer:I ActivityManager:E > $O/own.log; chmod 666 $O/*.log
  grep -q "Process: $G" $O/own.log && { echo "GBOARD CRASHED"; [ -f $O/old.dex ] && { cat $O/old.dex > $M; kill $(pidof $G); echo "old panel is back"; }; }
}
shown() { dumpsys input_method > $F; grep -q mInputShown=true $F && grep -q "mCurTokenDisplayId=$D$" $F; }
field() { am start -f 0x10008000 --display $D -n $P/.Field "$@" >/dev/null; sleep 0.7; input -d $D tap 500 300; sleep 0.8; }
tap() { shown || { echo "keyboard gone at: $3"; exit 4; }; input -d $D tap $1 $2; sleep ${4:-0.5}; }
# where the button with this name is: "x y", nothing when there is none
where() { uiautomator dump --windows /data/local/tmp/nbu.xml >/dev/null 2>&1; tr '>' '\n' < /data/local/tmp/nbu.xml | grep "package=\"$G" | grep -E "(content-desc|text)=\"$1\"" | tail -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | { read a b c d && echo "$(((a+c)/2)) $(((b+d)/2))"; }; }
press() { w=$(where "$1"); [ -n "$w" ] || { shown || echo "keyboard gone"; echo "no button: $1"; exit 5; }; log -t nbfield "> $1"; tap $w "$1" ${2:-0.6}; }
# our first page, also when the user has a tool in the bar. Leaves where our button is in $B
home() { B=$(where NextBoard); [ -n "$B" ] && { press NextBoard "$1"; return; }; B=$(where "$(cat /data/data/$G/files/nextboard.bar 2>/dev/null || echo Keys)"); [ -n "$B" ] || { shown || echo "keyboard gone"; echo "no button of ours"; exit 5; }; hold $B "our button" "$1"; }
hold() { shown || { echo "keyboard gone at: $3"; exit 4; }; input -d $D swipe $1 $2 $1 $2 700; sleep ${4:-0.6}; }
n=0; shot() { n=$((n+1)); $K shot $O/g$n.png; }
desc() { uiautomator dump --windows $O/ui-$1.xml >/dev/null 2>&1; chmod 666 $O/ui-$1.xml; }
. $2

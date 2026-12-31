#!/system/bin/sh
# As root: stand.sh <folder> [edit | finds | fix | scan | demo | words]. The panel in the test app, on the unseen screen; pictures into the folder. The phone's own keyboard is left alone. With "edit" the clip editor's pointers and buttons, the calculator and what else is newer, a run of its own as each has to end in 80 seconds. With "demo" no test, only the pictures for the readme; with "scan" the page Scan, with the root half for the test app.
H=$(cd "$(dirname "$0")/.." && pwd); K="sh $H/tools/screen.sh"; P=dev.nextboard.test
mkdir -p $1; cp $H/out/test.apk /data/local/tmp/nbtest.apk; pm install -r /data/local/tmp/nbtest.apk >/dev/null || exit 1; rm /data/local/tmp/nbtest.apk
trap '[ -z "$S" ] || kill $S; rm -rf /data/local/tmp/nbsvc; $K stop; am force-stop $P; rmdir /data/media/0/Pictures/NBTEST 2>/dev/null' EXIT; trap 'exit 1' TERM INT HUP
$K start </dev/null >/dev/null 2>&1; D=$(sed -n 's/^display //p' /data/local/tmp/nbt/log)
if [ "$2" = scan ]; then
  mkdir -p /data/local/tmp/nbsvc; cp $H/out/deck.dex /data/local/tmp/nbsvc/; grep -v '^late >' $H/module/service.sh > /data/local/tmp/nbsvc/service.sh; pm clear $P >/dev/null
  # once the app has its folder
  # the way a root app starts it, with its own busybox when there is one
  B=$(ls /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /data/adb/magisk/busybox 2>/dev/null | head -1)
  (until [ -d /data/data/$P/files ]; do sleep 0.2; done; sleep 0.5; NEXTBOARD_APP=$P ASH_STANDALONE=1 exec ${B:-/system/bin/env} sh /data/local/tmp/nbsvc/service.sh) >/dev/null 2>&1 </dev/null & S=$!
fi
T0=$(date '+%m-%d %H:%M:%S.000')
timeout 80 am instrument -w -r --no-hidden-api-checks -e display $D ${2:+-e $2 ${3:-1}} "$P/dev.nextboard.Stand\$Go" | grep -E "good|BAD|shortMsg|longMsg|crash"
logcat -d -T "$T0" -s nbstand:E AndroidRuntime:E nextboard:W | grep -v "^-----" | cut -c1-200 | head -60
for f in /sdcard/Android/data/$P/files/*.png; do cp $f $1/ && chmod 666 $1/${f##*/}; done
